import { DatePipe } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { Component, inject, OnInit, signal } from '@angular/core';
import { CreditApi, creditError, TelegramLinkStart, TelegramLinkState } from './credit-api';

@Component({
  selector: 'app-telegram-link',
  imports: [DatePipe],
  styles: `
    .telegram { display:flex; flex-wrap:wrap; gap:14px; align-items:center; overflow-wrap:anywhere }
    h2 { width:100% }
    i { font-size:30px; color:#168ac3 }
  `,
  templateUrl: './telegram-link.html',
})
export class TelegramLink implements OnInit {
  private readonly api = inject(CreditApi);
  protected readonly state = signal<TelegramLinkState | null>(null);
  protected readonly invite = signal<TelegramLinkStart | null>(null);
  protected readonly busy = signal(false);
  protected readonly error = signal('');

  ngOnInit(): void {
    void this.refresh();
  }

  protected async refresh(): Promise<void> {
    await this.run(async () => {
      const state = await this.api.telegramStatus();
      this.state.set(state);
      if (!state.attempt || state.telegramId) {
        this.invite.set(null);
      }
    });
  }

  protected async start(): Promise<void> {
    await this.run(async () => {
      const invite = await this.api.beginTelegramLink();
      this.invite.set(invite);
      this.state.set({
        configured: true,
        linked: false,
        attempt: null,
        telegramId: null,
        username: null,
        expiresAt: invite.expiresAt,
      });
    });
  }

  protected async confirm(attempt: string): Promise<void> {
    await this.run(async () => {
      this.state.set(await this.api.confirmTelegramLink(attempt));
      this.invite.set(null);
    });
  }

  private async run(action: () => Promise<void>): Promise<void> {
    if (this.busy()) {
      return;
    }
    this.busy.set(true);
    this.error.set('');
    try {
      await action();
    } catch (error) {
      this.error.set(error instanceof HttpErrorResponse && typeof error.error?.detail === 'string'
        ? error.error.detail : creditError(error));
    } finally {
      this.busy.set(false);
    }
  }
}
