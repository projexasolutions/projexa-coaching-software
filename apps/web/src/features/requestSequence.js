export function createRequestSequence() {
  let current = 0;
  return {
    begin() { current += 1; return current; },
    isCurrent(sequence) { return sequence === current; },
    invalidate() { current += 1; },
  };
}
