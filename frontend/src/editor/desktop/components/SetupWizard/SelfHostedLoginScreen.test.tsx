import {
  act,
  fireEvent,
  render,
  screen,
  waitFor,
} from "@testing-library/react";
import { MantineProvider } from "@mantine/core";
import { describe, expect, it, vi } from "vitest";
import { SelfHostedLoginScreen } from "./SelfHostedLoginScreen";
import "@testing-library/jest-dom/vitest";

const { loginWithSelfHostedOAuth } = vi.hoisted(() => ({
  loginWithSelfHostedOAuth: vi.fn(),
}));
vi.mock("@editor/services/authService", () => ({
  authService: { loginWithSelfHostedOAuth },
}));
vi.mock("@editor/routes/login/LoginHeader", () => ({
  default: ({ title }: { title: string }) => <h1>{title}</h1>,
}));
vi.mock("@editor/auth/ui/ProviderMark", () => ({
  ProviderMark: () => <span aria-hidden="true" />,
}));
vi.mock("@editor/ui/Logo", () => ({ Logo: () => <span aria-hidden="true" /> }));
vi.mock("@editor/config/lockedServer", () => ({
  isServerLockedByBuild: () => true,
}));

vi.mock("@editor/ui/Icon", () => ({ Icon: () => <span aria-hidden="true" /> }));

function setup() {
  const props = {
    serverUrl: "https://pdf.example.com",
    enabledOAuthProviders: [
      { id: "google", path: "/oauth2/authorization/google" },
    ],
    onLogin: vi.fn().mockResolvedValue(undefined),
    onRegister: vi.fn().mockResolvedValue(undefined),
    onSendRegisterOtp: vi.fn().mockResolvedValue({
      expiresInSeconds: 600,
      resendCooldownSeconds: 60,
    }),
    onOAuthSuccess: vi.fn().mockResolvedValue(undefined),
    mfaCode: "",
    setMfaCode: vi.fn(),
    requiresMfa: false,
    loading: false,
    error: null,
  };
  render(
    <MantineProvider>
      <SelfHostedLoginScreen {...props} />
    </MantineProvider>,
  );
  return props;
}

describe("desktop sign-in and registration", () => {
  it("keeps Google above the email form in both modes", () => {
    setup();
    const google = screen.getByRole("button", { name: /Google/ });
    expect(
      google.compareDocumentPosition(
        screen.getByRole("textbox", { name: /Email/ }),
      ) & Node.DOCUMENT_POSITION_FOLLOWING,
    ).toBeTruthy();
    fireEvent.click(screen.getByText("Đăng ký", { exact: true }));
    expect(screen.getByRole("button", { name: /Google/ })).toBeVisible();
    expect(
      screen.getByLabelText("Xác nhận mật khẩu", { exact: false }),
    ).toBeVisible();
  });

  it("opens the original OAuth flow and locks email submission until it finishes", async () => {
    let finish!: (user: { username: string }) => void;
    loginWithSelfHostedOAuth.mockImplementationOnce(
      () =>
        new Promise((resolve) => {
          finish = resolve;
        }),
    );
    const props = setup();
    fireEvent.click(screen.getByRole("button", { name: /Google/ }));
    expect(loginWithSelfHostedOAuth).toHaveBeenCalledWith(
      "/oauth2/authorization/google",
      props.serverUrl,
    );
    expect(screen.getByRole("textbox", { name: /Email/ })).toBeDisabled();
    await act(async () => {
      finish({ username: "Google User" });
    });
    await waitFor(() =>
      expect(props.onOAuthSuccess).toHaveBeenCalledWith({
        username: "Google User",
      }),
    );
  });

  it("sends OTP to the normalized email and displays the server expiry", async () => {
    const props = setup();
    fireEvent.click(screen.getByText("Đăng ký", { exact: true }));
    fireEvent.change(screen.getByRole("textbox", { name: /Email/ }), {
      target: { value: "User@example.com" },
    });
    fireEvent.change(screen.getByLabelText(/^Mật khẩu/), {
      target: { value: "test-password" },
    });
    fireEvent.change(screen.getByLabelText(/^Xác nhận mật khẩu/), {
      target: { value: "test-password" },
    });
    fireEvent.click(screen.getByRole("button", { name: "Đăng ký" }));
    await waitFor(() =>
      expect(props.onSendRegisterOtp).toHaveBeenCalledWith("user@example.com"),
    );
    expect(await screen.findByRole("status")).toHaveTextContent("10 phút");
    expect(props.onRegister).not.toHaveBeenCalled();
    fireEvent.change(screen.getByLabelText(/^Mã xác thực OTP/), {
      target: { value: "123456" },
    });
    fireEvent.click(screen.getByRole("button", { name: "Xác nhận" }));
    await waitFor(() =>
      expect(props.onRegister).toHaveBeenCalledWith(
        "user@example.com",
        "test-password",
        "123456",
      ),
    );
  });
});
