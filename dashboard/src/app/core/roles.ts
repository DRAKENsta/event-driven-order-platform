export function rolesFromAccessToken(accessToken: string | null | undefined): string[] {
  if (!accessToken) {
    return [];
  }
  const parts = accessToken.split('.');
  if (parts.length < 2) {
    return [];
  }
  try {
    const normalized = parts[1].replace(/-/g, '+').replace(/_/g, '/');
    const padded = normalized + '='.repeat((4 - (normalized.length % 4)) % 4);
    const payload = JSON.parse(atob(padded)) as {
      realm_access?: { roles?: string[] };
    };
    return payload.realm_access?.roles ?? [];
  } catch {
    return [];
  }
}

export function hasRole(accessToken: string | null | undefined, role: string): boolean {
  return rolesFromAccessToken(accessToken).includes(role);
}

export function isTerminalStatus(status: string | null | undefined): boolean {
  return status === 'CONFIRMED' || status === 'CANCELLED';
}
