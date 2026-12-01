import { describe, it, expect, vi, beforeEach } from "vitest";

import apiClient from "@editor/services/apiClient";
import {
  fetchToolRecommendations,
  recordToolUsage,
  resetToolRecommendationsAvailabilityForTests,
} from "@editor/api/toolRecommendations";

vi.mock("@editor/services/apiClient", () => ({
  default: { get: vi.fn(), post: vi.fn() },
}));

const mockGet = vi.mocked(apiClient.get);
const mockPost = vi.mocked(apiClient.post);

describe("toolRecommendations api", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    resetToolRecommendationsAvailabilityForTests();
  });

  describe("fetchToolRecommendations", () => {
    it("returns null without calling removed recommendation endpoints", async () => {
      expect(await fetchToolRecommendations("compare", 6)).toBeNull();
      expect(await fetchToolRecommendations(null)).toBeNull();
      expect(mockGet).not.toHaveBeenCalled();
    });
  });

  describe("recordToolUsage", () => {
    it("is a no-op without calling removed usage endpoints", async () => {
      await expect(
        recordToolUsage("merge", [["compress"], ["rotate"]]),
      ).resolves.toBeUndefined();
      await expect(recordToolUsage("compress")).resolves.toBeUndefined();
      expect(mockPost).not.toHaveBeenCalled();
    });
  });
});
