/**
 * Failure reporting stubs for local `pdf_tools` backend.
 * `pdf_tools` does not expose `/api/v1/file-run-events/*`, so reporting calls are no-ops.
 */

interface ToolFailureReport {
  operation: string;
  error: unknown;
  fileIds?: string[];
  fileNames?: string[];
}

export async function errorCodeOf(error: unknown): Promise<string | null> {
  const data = (error as { response?: { data?: unknown } })?.response?.data;
  if (!data) return null;

  const body = await asJson(data);
  const code = (body as { errorCode?: unknown })?.errorCode;
  return typeof code === "string" && code.trim() !== "" ? code : null;
}

async function asJson(data: unknown): Promise<unknown> {
  if (typeof data === "object" && data !== null && !isBlobLike(data)) {
    return data;
  }
  try {
    const text = isBlobLike(data)
      ? await data.text()
      : typeof data === "string"
        ? data
        : "";
    return text ? JSON.parse(text) : null;
  } catch {
    return null;
  }
}

function isBlobLike(value: unknown): value is { text: () => Promise<string> } {
  return (
    typeof value === "object" &&
    value !== null &&
    typeof (value as { text?: unknown }).text === "function"
  );
}

export async function reportKnownFailure(_report: {
  operation: string;
  errorCode: string;
  detail: string | null;
  fileIds?: string[];
}): Promise<void> {}

export async function reportToolFailure(
  _report: ToolFailureReport,
): Promise<void> {}

export async function reportFilesRemoved(_fileIds: string[]): Promise<void> {}

export function wasCancelled(error: unknown): boolean {
  const candidate = error as {
    code?: unknown;
    name?: unknown;
    message?: unknown;
    cause?: { code?: unknown; name?: unknown };
  };
  return (
    candidate?.code === "ERR_CANCELED" ||
    candidate?.cause?.code === "ERR_CANCELED" ||
    candidate?.name === "CanceledError" ||
    candidate?.cause?.name === "CanceledError" ||
    candidate?.message === "Operation was cancelled"
  );
}
