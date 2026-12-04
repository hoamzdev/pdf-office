import { fireEvent, render, screen } from "@testing-library/react";
import { MantineProvider } from "@mantine/core";
import { beforeEach, describe, expect, it, vi } from "vitest";
import "@testing-library/jest-dom/vitest";
import { GoogleDriveTabView } from "@editor/components/filesPage/GoogleDriveTabView";

const { listFiles } = vi.hoisted(() => ({ listFiles: vi.fn() }));
vi.mock("@editor/services/googleDriveService", () => ({
  GOOGLE_DRIVE_FOLDER_MIME: "application/vnd.google-apps.folder",
  googleDriveConfigured: () => true,
  isGoogleDriveConnected: () => false,
  authorizeGoogleDrive: async () => "token",
  listGoogleDriveFiles: listFiles,
  disconnectGoogleDrive: vi.fn(),
  downloadGoogleDriveFile: vi.fn(),
  uploadGoogleDriveFile: vi.fn(),
}));
vi.mock("@editor/ui/Icon", () => ({ Icon: () => <span aria-hidden="true" /> }));
vi.mock("@editor/components/toast", () => ({ alert: vi.fn() }));

beforeEach(() => {
  listFiles.mockReset();
});

describe("Drive connection results", () => {
  it("keeps the actual listing failure visible after consent", async () => {
    listFiles.mockRejectedValue(new Error("Google Drive API chưa được bật"));
    render(
      <MantineProvider>
        <GoogleDriveTabView onOpen={vi.fn()} onImport={vi.fn()} />
      </MantineProvider>,
    );
    fireEvent.click(
      screen.getByRole("button", { name: "Kết nối Google Drive" }),
    );
    expect(
      await screen.findByText("Google Drive API chưa được bật"),
    ).toBeVisible();
    expect(
      screen.queryByText("Có lỗi xảy ra. Vui lòng thử lại."),
    ).not.toBeInTheDocument();
  });

  it("shows the returned file list after connecting", async () => {
    listFiles.mockResolvedValue({
      files: [{ id: "one", name: "Report.pdf", mimeType: "application/pdf" }],
    });
    render(
      <MantineProvider>
        <GoogleDriveTabView onOpen={vi.fn()} onImport={vi.fn()} />
      </MantineProvider>,
    );
    fireEvent.click(
      screen.getByRole("button", { name: "Kết nối Google Drive" }),
    );
    expect(await screen.findByText("Report.pdf")).toBeVisible();
  });
});
