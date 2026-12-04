import {
  act,
  fireEvent,
  render,
  screen,
  waitFor,
} from "@testing-library/react";
import { MantineProvider } from "@mantine/core";
import { beforeEach, describe, expect, it, vi } from "vitest";
import "@testing-library/jest-dom/vitest";
import { WebAccountAccessForm } from "@editor/auth/ui/WebAccountAccessForm";
import type { SpringLoginState } from "@editor/auth/ui/useSpringLogin";

const { register, sendRegistrationOtp } = vi.hoisted(() => ({
  register: vi.fn(),
  sendRegistrationOtp: vi.fn(),
}));
vi.mock("@editor/auth/spring/springAuthClient", () => ({
  springAuth: { register, sendRegistrationOtp },
}));
vi.mock("@editor/auth/ssoAutoLogin", () => ({ clearSignedOutFlag: vi.fn() }));
vi.mock("@editor/ui/Logo", () => ({ Logo: () => <span aria-hidden="true" /> }));
vi.mock("@editor/auth/ui/ProviderMark", () => ({
  ProviderMark: () => <span aria-hidden="true" />,
}));

vi.mock("@editor/ui/Icon", () => ({ Icon: () => <span aria-hidden="true" /> }));

beforeEach(() => {
  vi.clearAllMocks();
});

function enterRegistration(email = "User@example.com") {
  fireEvent.change(screen.getByRole("textbox", { name: "Email" }), {
    target: { value: email },
  });
  fireEvent.change(screen.getByLabelText(/^Mật khẩu/), {
    target: { value: "test-password" },
  });
  fireEvent.change(screen.getByLabelText(/^Xác nhận mật khẩu/), {
    target: { value: "test-password" },
  });
}

function setup(initialMode: "login" | "register" = "login") {
  const state: SpringLoginState = {
    email: "",
    setEmail: vi.fn(),
    password: "",
    setPassword: vi.fn(),
    mfaCode: "",
    setMfaCode: vi.fn(),
    requiresMfa: false,
    error: null,
    setError: vi.fn(),
    isSubmitting: false,
    providers: ["/oauth2/authorization/google"],
    loginMethod: "all",
    isUserPassAllowed: true,
    hasProviders: true,
    signInWithEmail: vi.fn().mockResolvedValue(undefined),
    signInWithProvider: vi.fn().mockResolvedValue(undefined),
  };
  render(
    <MantineProvider>
      <WebAccountAccessForm state={state} initialMode={initialMode} />
    </MantineProvider>,
  );
  return state;
}

describe("web account access", () => {
  it("offers Google above email in both modes and submits the current login fields", async () => {
    const state = setup();
    const email = screen.getByRole("textbox", { name: "Email" });
    const google = screen.getByRole("button", { name: /Google/ });
    expect(
      google.compareDocumentPosition(email) & Node.DOCUMENT_POSITION_FOLLOWING,
    ).toBeTruthy();
    fireEvent.change(email, { target: { value: "User@example.com" } });
    fireEvent.change(screen.getByLabelText(/^Mật khẩu/), {
      target: { value: "existing-password" },
    });
    fireEvent.click(screen.getByRole("button", { name: "Đăng nhập" }));
    await waitFor(() =>
      expect(state.signInWithEmail).toHaveBeenCalledWith({
        email: "user@example.com",
        password: "existing-password",
      }),
    );
    fireEvent.click(screen.getByText("Đăng ký", { exact: true }));
    fireEvent.click(screen.getByRole("button", { name: /Google/ }));
    await waitFor(() =>
      expect(state.signInWithProvider).toHaveBeenCalledWith(
        "/oauth2/authorization/google",
      ),
    );
  });

  it("sends OTP then registers with the email, password and six-digit code", async () => {
    sendRegistrationOtp.mockResolvedValueOnce({
      expiresInSeconds: 300,
      resendCooldownSeconds: 60,
    });
    register.mockResolvedValueOnce({ error: null });
    setup("register");
    fireEvent.change(screen.getByRole("textbox", { name: "Email" }), {
      target: { value: "User@example.com" },
    });
    expect(screen.queryByLabelText(/^Mã xác thực OTP/)).not.toBeInTheDocument();
    enterRegistration();
    fireEvent.click(screen.getByRole("button", { name: "Đăng ký" }));
    await waitFor(() =>
      expect(sendRegistrationOtp).toHaveBeenCalledWith("user@example.com"),
    );
    expect(await screen.findByRole("status")).toHaveTextContent("5 phút");
    expect(
      screen.getByRole("button", { name: /Gửi lại mã sau/ }),
    ).toBeDisabled();
    expect(
      screen.queryByRole("textbox", { name: "Email" }),
    ).not.toBeInTheDocument();
    expect(screen.queryByLabelText(/^Mật khẩu/)).not.toBeInTheDocument();
    expect(
      screen.queryByRole("button", { name: /Google/ }),
    ).not.toBeInTheDocument();
    expect(register).not.toHaveBeenCalled();
    fireEvent.change(screen.getByLabelText(/^Mã xác thực OTP/), {
      target: { value: "123456" },
    });
    fireEvent.click(screen.getByRole("button", { name: "Xác nhận" }));
    await waitFor(() =>
      expect(register).toHaveBeenCalledWith({
        email: "user@example.com",
        password: "test-password",
        otpCode: "123456",
      }),
    );
  });

  it("shows a send failure and allows retry without claiming the OTP was sent", async () => {
    sendRegistrationOtp.mockRejectedValueOnce(new Error("SMTP unavailable"));
    setup("register");
    fireEvent.change(screen.getByRole("textbox", { name: "Email" }), {
      target: { value: "user@example.com" },
    });
    enterRegistration("user@example.com");
    fireEvent.click(screen.getByRole("button", { name: "Đăng ký" }));
    expect(await screen.findByText("SMTP unavailable")).toBeVisible();
    expect(screen.queryByRole("status")).not.toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Đăng ký" })).toBeEnabled();
  });

  it("blocks email actions while the Google flow is pending", async () => {
    const state = setup();
    let finish!: () => void;
    vi.mocked(state.signInWithProvider).mockImplementationOnce(
      () =>
        new Promise<void>((resolve) => {
          finish = resolve;
        }),
    );
    fireEvent.click(screen.getByRole("button", { name: /Google/ }));
    expect(screen.getByRole("textbox", { name: "Email" })).toBeDisabled();
    await act(async () => finish());
    expect(screen.getByRole("textbox", { name: "Email" })).toBeEnabled();
  });
  it("does not send OTP until the registration details are valid", () => {
    setup("register");
    enterRegistration();
    fireEvent.change(screen.getByLabelText(/^Xác nhận mật khẩu/), {
      target: { value: "different-password" },
    });
    fireEvent.click(screen.getByRole("button", { name: "Đăng ký" }));
    expect(screen.getByRole("alert")).toHaveTextContent("không khớp");
    expect(sendRegistrationOtp).not.toHaveBeenCalled();
    expect(register).not.toHaveBeenCalled();
  });

  it("allows changing email and sends the code to the new address", async () => {
    sendRegistrationOtp.mockResolvedValue({
      expiresInSeconds: 300,
      resendCooldownSeconds: 60,
    });
    setup("register");
    enterRegistration();
    fireEvent.click(screen.getByRole("button", { name: "Đăng ký" }));
    expect(
      await screen.findByRole("heading", { name: "Xác thực email" }),
    ).toBeVisible();
    fireEvent.click(
      screen.getByRole("button", { name: "Sửa thông tin đăng ký" }),
    );
    fireEvent.change(screen.getByRole("textbox", { name: "Email" }), {
      target: { value: "other@example.com" },
    });
    fireEvent.click(screen.getByRole("button", { name: "Đăng ký" }));
    await waitFor(() =>
      expect(sendRegistrationOtp).toHaveBeenLastCalledWith("other@example.com"),
    );
    expect(await screen.findByRole("status")).toHaveTextContent(
      "other@example.com",
    );
  });

  it("keeps verification open after a rejected OTP so it can be corrected", async () => {
    sendRegistrationOtp.mockResolvedValueOnce({
      expiresInSeconds: 300,
      resendCooldownSeconds: 60,
    });
    register.mockResolvedValueOnce({ error: { message: "Mã OTP không đúng" } });
    const state = setup("register");
    enterRegistration();
    fireEvent.click(screen.getByRole("button", { name: "Đăng ký" }));
    const code = await screen.findByLabelText(/^Mã xác thực OTP/);
    fireEvent.change(code, { target: { value: "111111" } });
    fireEvent.click(screen.getByRole("button", { name: "Xác nhận" }));
    await waitFor(() =>
      expect(state.setError).toHaveBeenCalledWith("Mã OTP không đúng"),
    );
    expect(code).toBeVisible();
    register.mockResolvedValueOnce({ error: null });
    fireEvent.change(code, { target: { value: "222222" } });
    fireEvent.click(screen.getByRole("button", { name: "Xác nhận" }));
    await waitFor(() =>
      expect(register).toHaveBeenLastCalledWith({
        email: "user@example.com",
        password: "test-password",
        otpCode: "222222",
      }),
    );
  });
});
