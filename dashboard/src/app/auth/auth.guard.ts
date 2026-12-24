import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { map } from 'rxjs';
import { AuthSession } from './auth-session';

export const authGuard: CanActivateFn = () => {
  const session = inject(AuthSession);
  const router = inject(Router);
  return session.ready$.pipe(
    map(({ isAuthenticated }) =>
      isAuthenticated ? true : router.createUrlTree(['/login']),
    ),
  );
};
