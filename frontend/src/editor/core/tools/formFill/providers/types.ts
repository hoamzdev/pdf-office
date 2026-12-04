/** Extract and fill existing PDF fields in the viewer. */
import type { FormField } from "@editor/tools/formFill/types";

export interface IFormDataProvider {
  /** Unique identifier for the provider (for debugging/logging) */
  readonly name: string;

  /**
   * Extract form fields with their coordinates from a PDF file.
   * Returns the same FormField[] shape regardless of provider.
   */
  fetchFields(file: File | Blob): Promise<FormField[]>;

  /**
   * Apply filled values to a PDF and return the resulting PDF blob.
   * @param file - The original PDF
   * @param values - Map of field name → value
   * @param flatten - Whether to flatten the form (make fields non-editable)
   * @returns The filled PDF as a Blob
   */
  fillForm(
    file: File | Blob,
    values: Record<string, string>,
    flatten: boolean,
  ): Promise<Blob>;
}
