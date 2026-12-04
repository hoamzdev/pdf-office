import { afterAll, beforeEach, describe, expect, it, vi } from "vitest";
import { AxiosError } from "axios";
import { springAuth } from "@editor/auth/spring/springAuthClient";

const { get, post, savePlatformToken } = vi.hoisted(() => ({
  get: vi.fn(),
  post: vi.fn(),
  savePlatformToken: vi.fn(),
}));
vi.mock("@editor/auth/config", () => ({
  getSpringAuthConfig: () => ({
    http: { get, post },
    basePath: "",
    platform: { savePlatformToken },
  }),
}));

beforeEach(() => {
  vi.clearAllMocks();
  localStorage.clear();
  document.cookie = "XSRF-TOKEN=; max-age=0";
  get.mockResolvedValue({ data: { token: "csrf-test" } });
});
afterAll(() => springAuth.destroy());

describe("registration HTTP transport", () => {
  it("requests the OTP with CSRF and returns the backend timing", async () => {
    const data = {
      email: "user@example.com",
      expiresInSeconds: 300,
      resendCooldownSeconds: 60,
    };
    post.mockResolvedValueOnce({ data });
    expect(await springAuth.sendRegistrationOtp(" User@example.com ")).toEqual(
      data,
    );
    expect(post).toHaveBeenCalledWith(
      "/api/v1/auth/register/otp",
      { email: "user@example.com" },
      expect.objectContaining({
        withCredentials: true,
        headers: { "X-XSRF-TOKEN": "csrf-test" },
      }),
    );
  });

  it("preserves the OTP and CSRF token on the registration request", async () => {
    post.mockResolvedValueOnce({
      data: {
        user: { id: "user-1", email: "user@example.com" },
        session: { access_token: "test-token", expires_in: 900 },
      },
    });
    const result = await springAuth.register({
      email: "user@example.com",
      password: "test-password",
      otpCode: " 123456 ",
    });
    expect(result.error).toBeNull();
    expect(post).toHaveBeenCalledWith(
      "/api/v1/auth/register",
      expect.objectContaining({
        email: "user@example.com",
        password: "test-password",
        otpCode: "123456",
      }),
      expect.objectContaining({ headers: { "X-XSRF-TOKEN": "csrf-test" } }),
    );
    expect(savePlatformToken).toHaveBeenCalledWith("test-token");
  });

  it("reports the backend failure without returning a success response", async () => {
    const error = new AxiosError("502");
    error.response = {
      data: { message: "Mail service unavailable" },
    } as NonNullable<AxiosError["response"]>;
    post.mockRejectedValueOnce(error);
    await expect(
      springAuth.sendRegistrationOtp("user@example.com"),
    ).rejects.toThrow("Mail service unavailable");
  });
});
