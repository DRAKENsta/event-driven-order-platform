import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { OidcSecurityService } from 'angular-auth-oidc-client';
import { map, of, switchMap } from 'rxjs';
import { hasRole } from '../core/roles';
import { AuthSession } from './auth-session';

export const adminGuard: CanActivateFn = () => {
  const session = inject(AuthSession);
  const oidc = inject(OidcSecurityService);
  const router = inject(Router);
  return session.ready$.pipe(
    switchMap(({ isAuthenticated }) => {
      if (!isAuthenticated) {
        return of(router.createUrlTree(['/login']));
      }
      return oidc.getAccessToken().pipe(
        map((token) => (hasRole(token, 'admin') ? true : router.createUrlTree(['/orders']))),
      );
    }),
  );
};
