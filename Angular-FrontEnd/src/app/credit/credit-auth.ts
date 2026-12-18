import { Injectable, signal } from '@angular/core';
import Keycloak from 'keycloak-js';

@Injectable({ providedIn: 'root' })
export class CreditAuth {
  private readonly keycloak = new Keycloak({
    url: 'http://localhost:8090',
    realm: 'ebank',
    clientId: 'ebank-angular',
  });
  private readonly redirectUri = new URL('/credits', window.location.origin).href;
  private readonly session = signal<{ username: string; client: boolean; advisor: boolean } | null>(null);
  private readonly initializationError = signal(false);

  readonly user = this.session.asReadonly();
  readonly unavailable = this.initializationError.asReadonly();

  async initialize(): Promise<void> {
    try {
      await this.keycloak.init({
        onLoad: window.location.pathname === '/credits' ? 'check-sso' : undefined,
        pkceMethod: 'S256',
        checkLoginIframe: false,
        redirectUri: this.redirectUri,
        silentCheckSsoRedirectUri: new URL('/silent-check-sso.html', window.location.origin).href,
        silentCheckSsoFallback: false,
        messageReceiveTimeout: 5000,
      });
      this.keycloak.onAuthLogout = () => this.session.set(null);

      if (this.keycloak.authenticated) {
        this.session.set({
          username: this.keycloak.tokenParsed?.['preferred_username'] ?? '',
          client: this.keycloak.hasRealmRole('CLIENT'),
          advisor: this.keycloak.hasRealmRole('ADVISOR'),
        });
      }
    } catch {
      this.initializationError.set(true);
    }
  }

  login(): Promise<void> {
    return this.keycloak.login({ redirectUri: this.redirectUri });
  }

  logout(): Promise<void> {
    return this.keycloak.logout({ redirectUri: this.redirectUri });
  }

  async accessToken(): Promise<string> {
    try {
      await this.keycloak.updateToken(30);
      if (this.keycloak.token) {
        return this.keycloak.token;
      }
    } catch {
      this.keycloak.clearToken();
    }
    this.session.set(null);
    throw new Error('Your session expired. Sign in again.');
  }
}
