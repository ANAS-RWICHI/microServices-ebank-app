import { Component, inject, signal } from '@angular/core';
import { RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { CreditAuth } from './credit/credit-auth';

@Component({
  selector: 'app-root',
  imports: [RouterOutlet, RouterLink, RouterLinkActive],
  templateUrl: './app.html',
  styleUrl: './app.css'
})
export class App {
  protected readonly auth = inject(CreditAuth);
  protected readonly authError = signal(false);

  protected async changeSession(): Promise<void> {
    this.authError.set(false);
    try {
      await (this.auth.user() ? this.auth.logout() : this.auth.login());
    } catch {
      this.authError.set(true);
    }
  }
}
