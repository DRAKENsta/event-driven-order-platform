import { Injectable, inject } from '@angular/core';
import { OidcSecurityService } from 'angular-auth-oidc-client';
import { Observable, shareReplay } from 'rxjs';

@Injectable({ providedIn: 'root' })
export class AuthSession {
  private readonly oidc = inject(OidcSecurityService);
  readonly ready$: Observable<{ isAuthenticated: boolean }> = this.oidc
    .checkAuth()
    .pipe(shareReplay({ bufferSize: 1, refCount: false }));

  constructor() {
    this.ready$.subscribe();
  }
}
