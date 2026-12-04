import type { SavedSignature } from "@editor/types/signature";

export type StorageType = "backend" | "localStorage";

interface SignatureStorageCapabilities {
  supportsBackend: boolean;
  storageType: StorageType;
}

/**
 * Browser localStorage signature storage for the local `pdf_tools` backend.
 */
class SignatureStorageService {
  private readonly STORAGE_KEY = "hvh:saved-signatures:v1";

  async detectCapabilities(): Promise<SignatureStorageCapabilities> {
    return {
      supportsBackend: false,
      storageType: "localStorage",
    };
  }

  async getStorageType(): Promise<StorageType> {
    return "localStorage";
  }

  async loadSignatures(): Promise<SavedSignature[]> {
    return this._loadFromLocalStorage();
  }

  async saveSignature(signature: SavedSignature): Promise<void> {
    signature.scope = "localStorage";
    this._saveToLocalStorage(signature);
  }

  async deleteSignature(id: string): Promise<void> {
    this._deleteFromLocalStorage(id);
  }

  async updateSignatureLabel(id: string, label: string): Promise<void> {
    this._updateLabelInLocalStorage(id, label);
  }

  private _loadFromLocalStorage(): SavedSignature[] {
    try {
      const raw = localStorage.getItem(this.STORAGE_KEY);
      if (!raw) return [];
      const signatures = JSON.parse(raw);
      return signatures.map((sig: SavedSignature) => ({
        ...sig,
        scope: "localStorage" as const,
      }));
    } catch {
      return [];
    }
  }

  private _saveToLocalStorage(signature: SavedSignature): void {
    const signatures = this._loadFromLocalStorage();
    const index = signatures.findIndex((s) => s.id === signature.id);

    if (index >= 0) {
      signatures[index] = signature;
    } else {
      signatures.unshift(signature);
    }

    localStorage.setItem(this.STORAGE_KEY, JSON.stringify(signatures));
  }

  private _deleteFromLocalStorage(id: string): void {
    const signatures = this._loadFromLocalStorage();
    const filtered = signatures.filter((s) => s.id !== id);
    localStorage.setItem(this.STORAGE_KEY, JSON.stringify(filtered));
  }

  private _updateLabelInLocalStorage(id: string, label: string): void {
    const signatures = this._loadFromLocalStorage();
    const signature = signatures.find((s) => s.id === id);
    if (signature) {
      signature.label = label;
      signature.updatedAt = Date.now();
      localStorage.setItem(this.STORAGE_KEY, JSON.stringify(signatures));
    }
  }

  async migrateToBackend(): Promise<{ migrated: number; failed: number }> {
    return { migrated: 0, failed: 0 };
  }
}

export const signatureStorageService = new SignatureStorageService();
