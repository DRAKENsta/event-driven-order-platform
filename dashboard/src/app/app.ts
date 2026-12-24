import { Component, OnInit, inject, signal } from '@angular/core';
import { RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatToolbarModule } from '@angular/material/toolbar';
import { OidcSecurityService } from 'angular-auth-oidc-client';
import { AuthSession } from './auth/auth-session';
import { hasRole } from './core/roles';

@Component({
  selector: 'app-root',
  imports: [RouterOutlet, RouterLink, RouterLinkActive, MatButtonModule, MatToolbarModule],
  templateUrl: './app.html',
  styleUrl: './app.scss',
})
export class App implements OnInit {
  private readonly oidc = inject(OidcSecurityService);
  private readonly session = inject(AuthSession);

  protected readonly authenticated = signal(false);
  protected readonly username = signal('');
  protected readonly admin = signal(false);

  ngOnInit(): void {
    this.session.ready$.subscribe(({ isAuthenticated }) => {
      this.authenticated.set(isAuthenticated);
      if (!isAuthenticated) {
        this.username.set('');
        this.admin.set(false);
        return;
      }
      this.oidc.getAccessToken().subscribe((token) => {
        this.admin.set(hasRole(token, 'admin'));
        this.username.set(usernameFromToken(token));
      });
      this.oidc.getUserData().subscribe((user) => {
        const name = user?.preferred_username ?? user?.email;
        if (name) {
          this.username.set(name);
        }
      });
    });
  }

  protected login(): void {
    this.oidc.authorize();
  }

  protected logout(): void {
    this.oidc.logoff().subscribe();
  }
}

function usernameFromToken(token: string): string {
  const parts = token.split('.');
  if (parts.length < 2) {
    return '';
  }
  try {
    const normalized = parts[1].replace(/-/g, '+').replace(/_/g, '/');
    const padded = normalized + '='.repeat((4 - (normalized.length % 4)) % 4);
    const payload = JSON.parse(atob(padded)) as { preferred_username?: string };
    return payload.preferred_username ?? '';
  } catch {
    return '';
  }
}
