export interface PortalRequestFence {
  next(): number;
  isCurrent(requestId: number): boolean;
  invalidate(): void;
}
export function createPortalRequestFence(): PortalRequestFence;
