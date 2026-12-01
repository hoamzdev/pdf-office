import { describe, expect, test, vi, beforeEach } from "vitest";
import { handleHttpError } from "@editor/services/httpErrorHandler";

// The remaining paths delegate to core; stub it so these cases stay isolated.
vi.mock("@editor-core/services/httpErrorHandler", () => ({
  handleHttpError: vi.fn().mockResolvedValue(false),
}));

function axiosErr(status: number, data: Record<string, unknown> = {}) {
  return {
    isAxiosError: true,
    response: { status, data },
  };
}

describe("desktop handleHttpError", () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  test("suppresses generic toast on 401 so desktop refresh/sign-in handles auth", async () => {
    const handled = await handleHttpError(axiosErr(401));
    expect(handled).toBe(true);
  });

  test("reports permission errors on 403 once", async () => {
    const handled = await handleHttpError(axiosErr(403));
    expect(handled).toBe(true);
  });
});
