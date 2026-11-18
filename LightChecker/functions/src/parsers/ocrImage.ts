import sharp from "sharp";
import { createWorker, type Worker } from "tesseract.js";

export type OcrRecognizeFn = (raw: Buffer) => Promise<string>;

function createWorkerSlot(): { promise: Promise<Worker> | null } {
  return { promise: null };
}

async function preprocessForOcr(raw: Buffer): Promise<Buffer> {
  return sharp(raw)
    .greyscale()
    .normalize()
    .sharpen({ sigma: 2 })
    .threshold(128)
    .resize({ width: 2000, withoutEnlargement: false })
    .png({ compressionLevel: 1 })
    .toBuffer();
}

/**
 * Run a batch with a single lazily-initialized Tesseract worker ("ukr+eng").
 * If no images need OCR (e.g. fingerprints matched), the WASM worker is never spawned.
 * If 1+ images are processed, the worker is reused and terminated in `finally`.
 */
export async function withOcrWorker<T>(
  fn: (ocr: OcrRecognizeFn) => Promise<T>,
): Promise<T> {
  const slot = createWorkerSlot();

  const getWorker = (): Promise<Worker> => {
    if (!slot.promise) {
      slot.promise = createWorker("ukr+eng", undefined, { logger: () => {} });
    }
    return slot.promise;
  };

  const recognize: OcrRecognizeFn = async (raw: Buffer) => {
    const processed = await preprocessForOcr(raw);
    const worker = await getWorker();
    const {
      data: { text },
    } = await worker.recognize(processed);
    return text;
  };

  try {
    return await fn(recognize);
  } finally {
    if (slot.promise) {
      try {
        const worker = await slot.promise;
        await worker.terminate();
      } catch {
        // Worker failed to initialize; nothing to terminate.
      }
    }
  }
}

/**
 * Preprocess a single image and run Ukrainian+English OCR with a dedicated worker.
 * For batch jobs prefer {@link withOcrWorker}.
 */
export async function ocrImage(raw: Buffer): Promise<string> {
  return withOcrWorker((recognize) => recognize(raw));
}