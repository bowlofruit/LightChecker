export function extractDashTimeRanges(text: string): [number, number][] {
  const re = /(\d{1,2}):(\d{2})\s*[-–—\u2212]\s*(\d{1,2}):(\d{2})/g;
  const results: [number, number][] = [];
  let m: RegExpExecArray | null;
  while ((m = re.exec(text)) !== null) {
    const startMin = parseInt(m[1]!, 10) * 60 + parseInt(m[2]!, 10);
    const endMin = parseInt(m[3]!, 10) * 60 + parseInt(m[4]!, 10);
    if (startMin >= 0 && startMin <= endMin && endMin <= 1440) {
      results.push([startMin, endMin]);
    }
  }
  return results;
}

export function extractWordTimeRanges(text: string): [number, number][] {
  const re = /з\s+(\d{1,2}):(\d{2})\s+(?:до|по)\s+(\d{1,2}):(\d{2})/gi;
  const results: [number, number][] = [];
  let m: RegExpExecArray | null;
  while ((m = re.exec(text)) !== null) {
    const startMin = parseInt(m[1]!, 10) * 60 + parseInt(m[2]!, 10);
    const endMin = parseInt(m[3]!, 10) * 60 + parseInt(m[4]!, 10);
    if (startMin >= 0 && startMin <= endMin && endMin <= 1440) {
      results.push([startMin, endMin]);
    }
  }
  return results;
}
