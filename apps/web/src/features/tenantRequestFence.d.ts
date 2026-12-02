export interface TenantRequestToken {
  tenantId: string | null;
  epoch: number;
}

export interface TenantRequestFence {
  setTenant(nextTenantId: string | null): TenantRequestToken;
  capture(): TenantRequestToken;
  isCurrent(request: TenantRequestToken | null | undefined): boolean;
  invalidate(): void;
}

export function createTenantRequestFence(): TenantRequestFence;
