import sharp from "sharp";
import { createWorker, type Worker } from "tesseract.js";

export type OcrRecognizeFn = (raw: Buffer) => Promise<string>;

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

export async function withOcrWorker<T>(
  fn: (ocr: OcrRecognizeFn) => Promise<T>,
): Promise<T> {
  let workerPromise: Promise<Worker> | null = null;

  const getWorker = (): Promise<Worker> => {
    if (!workerPromise) {
      workerPromise = createWorker("ukr+eng", undefined, { logger: () => {} });
    }
    return workerPromise;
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
    if (workerPromise) {
      const worker = await workerPromise.catch(() => null);
      if (worker) {
        await worker.terminate();
      }
    }
  }
}

export async function ocrImage(raw: Buffer): Promise<string> {
  return withOcrWorker((recognize) => recognize(raw));
}