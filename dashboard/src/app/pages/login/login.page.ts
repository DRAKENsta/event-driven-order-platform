import { Component, OnInit, inject } from '@angular/core';
import { Router } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { OidcSecurityService } from 'angular-auth-oidc-client';
import { AuthSession } from '../../auth/auth-session';

@Component({
  selector: 'app-login-page',
  imports: [MatButtonModule],
  template: `
    <section class="panel login">
      <h1>Sign in to place and track orders</h1>
      <p>
        The dashboard uses Keycloak authorization code flow with PKCE. Local demo accounts are
        <code>customer</code> and <code>admin</code>.
      </p>
      <button mat-flat-button type="button" (click)="login()">Continue with Keycloak</button>
    </section>
  `,
  styles: `
    .login {
      max-width: 560px;
      margin: 3rem auto;
    }
    h1 {
      margin-top: 0;
    }
    p {
      color: #526072;
      line-height: 1.5;
    }
  `,
})
export class LoginPage implements OnInit {
  private readonly oidc = inject(OidcSecurityService);
  private readonly session = inject(AuthSession);
  private readonly router = inject(Router);

  ngOnInit(): void {
    this.session.ready$.subscribe(({ isAuthenticated }) => {
      if (isAuthenticated) {
        void this.router.navigateByUrl('/orders');
      } else {
        this.oidc.authorize();
      }
    });
  }

  login(): void {
    this.oidc.authorize();
  }
}
