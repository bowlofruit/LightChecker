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
  poolSize = Math.max(1, Number(process.env.OCR_WORKERS ?? 2)),
): Promise<T> {
  const idle: Worker[] = [];
  const waiters: Array<(w: Worker) => void> = [];
  const allWorkers: Worker[] = [];
  let created = 0;

  const acquire = async (): Promise<Worker> => {
    const existing = idle.pop();
    if (existing) return existing;
    if (created < poolSize) {
      created++;
      try {
        const worker = await createWorker("ukr+eng", undefined, {
          logger: () => {},
        });
        allWorkers.push(worker);
        return worker;
      } catch (err) {
        created--;
        throw err;
      }
    }
    return new Promise<Worker>((resolve) => waiters.push(resolve));
  };

  const release = (worker: Worker): void => {
    const next = waiters.shift();
    if (next) next(worker);
    else idle.push(worker);
  };

  const recognize: OcrRecognizeFn = async (raw: Buffer) => {
    const processed = await preprocessForOcr(raw);
    const worker = await acquire();
    try {
      const {
        data: { text },
      } = await worker.recognize(processed);
      return text;
    } finally {
      release(worker);
    }
  };

  try {
    return await fn(recognize);
  } finally {
    await Promise.allSettled(allWorkers.map((w) => w.terminate()));
  }
}

export async function ocrImage(raw: Buffer): Promise<string> {
  return withOcrWorker((recognize) => recognize(raw), 1);
}
