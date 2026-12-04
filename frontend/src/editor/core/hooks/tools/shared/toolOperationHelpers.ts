import {
  HVHFile,
  FileId,
  HVHFileStub,
  createHVHFile,
  ProcessedFileMetadata,
  createNewHVHFileStub,
} from "@editor/types/fileContext";

/**
 * Builds parallel inputFileIds and inputHVHFileStubs arrays from the valid input files.
 * Falls back to a fresh stub when the file is not found in the current context state
 * (e.g. it was removed between operation start and this point).
 */
export function buildInputTracking(
  validFiles: HVHFile[],
  selectors: {
    getHVHFileStub: (id: FileId) => HVHFileStub | undefined;
  },
): { inputFileIds: FileId[]; inputHVHFileStubs: HVHFileStub[] } {
  const inputFileIds: FileId[] = [];
  const inputHVHFileStubs: HVHFileStub[] = [];
  for (const file of validFiles) {
    const fileId = file.fileId;
    const record = selectors.getHVHFileStub(fileId);
    if (record) {
      inputFileIds.push(fileId);
      inputHVHFileStubs.push(record);
    } else {
      console.debug(`No file stub found for file: ${file.name}`);
      inputFileIds.push(fileId);
      inputHVHFileStubs.push(createNewHVHFileStub(file, fileId));
    }
  }
  return { inputFileIds, inputHVHFileStubs };
}

/**
 * Creates parallel outputHVHFileStubs and outputHVHFiles arrays from processed files.
 * The stubFactory determines how each stub is constructed (child version vs fresh root).
 */
export function buildOutputPairs(
  processedFiles: File[],
  thumbnails: string[],
  metadataArray: Array<ProcessedFileMetadata | undefined>,
  stubFactory: (
    file: File,
    thumbnail: string,
    metadata: ProcessedFileMetadata | undefined,
    index: number,
  ) => HVHFileStub,
): {
  outputHVHFileStubs: HVHFileStub[];
  outputHVHFiles: HVHFile[];
} {
  const outputHVHFileStubs = processedFiles.map((file, index) =>
    stubFactory(file, thumbnails[index], metadataArray[index], index),
  );
  const outputHVHFiles = processedFiles.map((file, index) =>
    createHVHFile(file, outputHVHFileStubs[index].id),
  );
  return { outputHVHFileStubs, outputHVHFiles };
}
