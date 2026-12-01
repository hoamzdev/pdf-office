import React from "react";
import i18n from "i18next";
import { describe, expect, it, vi } from "vitest";

vi.mock("@editor/contexts/ViewerContext", () => ({
  ViewerContext: React.createContext(null),
}));
vi.mock("@editor/services/fileStorage", () => ({ fileStorage: {} }));
vi.mock("@editor/data/processorEntitySearch", () => ({
  useProcessorEntityGroups: vi.fn(),
}));
vi.mock("@editor/data/settingsContentSearch", () => ({
  findSettingsContentMatch: () => null,
  buildMatchSnippet: vi.fn(),
}));

import { rankSettingsResults } from "@editor/hooks/useSuperSearch";

describe("local pdf_tools settings search", () => {
  it("hides Account when login is disabled", () => {
    const results = rankSettingsResults(
      "account",
      i18n.t,
      { isAdmin: false, loginEnabled: false, showSettingsWhenNoLogin: true },
      vi.fn(),
    );

    expect(results.map((result) => result.key)).not.toContain(
      "setting-section:account",
    );
  });

  it("keeps Account available when login is enabled and opens the Account section", () => {
    const openSettings = vi.fn();
    const results = rankSettingsResults(
      "account",
      i18n.t,
      { isAdmin: false, loginEnabled: true },
      openSettings,
    );
    const account = results.find(
      (result) => result.key === "setting-section:account",
    );

    expect(account).toBeDefined();
    void account?.onSelect();
    expect(openSettings).toHaveBeenCalledWith("account");
  });
});
