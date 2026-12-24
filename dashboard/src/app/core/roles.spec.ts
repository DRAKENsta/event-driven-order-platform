import { hasRole, isTerminalStatus, rolesFromAccessToken } from './roles';

function tokenWithRoles(roles: string[]): string {
  const payload = btoa(JSON.stringify({ realm_access: { roles } }))
    .replace(/\+/g, '-')
    .replace(/\//g, '_')
    .replace(/=+$/g, '');
  return `header.${payload}.sig`;
}

describe('rolesFromAccessToken', () => {
  it('reads Keycloak realm roles from the access token', () => {
    expect(rolesFromAccessToken(tokenWithRoles(['customer', 'admin']))).toEqual([
      'customer',
      'admin',
    ]);
  });

  it('returns an empty list for a missing or malformed token', () => {
    expect(rolesFromAccessToken(null)).toEqual([]);
    expect(rolesFromAccessToken('not-a-jwt')).toEqual([]);
  });

  it('detects the admin role', () => {
    expect(hasRole(tokenWithRoles(['admin']), 'admin')).toBe(true);
    expect(hasRole(tokenWithRoles(['customer']), 'admin')).toBe(false);
  });
});

describe('isTerminalStatus', () => {
  it('treats confirmed and cancelled orders as finished', () => {
    expect(isTerminalStatus('CONFIRMED')).toBe(true);
    expect(isTerminalStatus('CANCELLED')).toBe(true);
    expect(isTerminalStatus('PENDING')).toBe(false);
  });
});
