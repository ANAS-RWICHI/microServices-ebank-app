import { DatePipe } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { Component, computed, effect, inject, OnInit, signal } from '@angular/core';
import { CreditApi, creditError, TelegramLinkStart, TelegramLinkState } from './credit-api';

@Component({
  selector: 'app-telegram-link',
  imports: [DatePipe],
  styles: `
    .telegram { display:flex; flex-wrap:wrap; gap:14px; align-items:center; overflow-wrap:anywhere }
    h2 { width:100% }
    i { font-size:30px; color:#168ac3 }
    .manual { display:grid; gap:10px; width:100%; border-top:1px solid var(--line); padding-top:14px }
    .manual code { user-select:all; overflow-wrap:anywhere }
  `,
  templateUrl: './telegram-link.html',
})
export class TelegramLink implements OnInit {
  private readonly api = inject(CreditApi);
  protected readonly state = signal<TelegramLinkState | null>(null);
  protected readonly invite = signal<TelegramLinkStart | null>(null);
  protected readonly manual = computed(() => {
    const invitation = this.invite();
    if (!invitation) return null;
    const url = new URL(invitation.url);
    const challenge = url.searchParams.get('start');
    if (!challenge || !/^[\w-]{43}$/.test(challenge)) return null;
    return { bot: '@' + url.pathname.slice(1), command: '/start ' + challenge };
  });
  protected readonly copyStatus = signal<'idle' | 'copied' | 'manual'>('idle');
  protected readonly busy = signal(false);
  protected readonly error = signal('');

  constructor() {
    effect(onCleanup => {
      const pending = this.state();
      if (!pending?.expiresAt || pending.linked || pending.telegramId || this.error()) return;
      const check = () => {
        if (!document.hidden) void this.refresh();
      };
      const timer = window.setInterval(check, 5000);
      window.addEventListener('focus', check);
      onCleanup(() => {
        window.clearInterval(timer);
        window.removeEventListener('focus', check);
      });
    });
  }

  protected async copyCommand(): Promise<void> {
    const link = this.manual();
    if (!link) return;
    try {
      await navigator.clipboard.writeText(link.command);
      this.copyStatus.set('copied');
    } catch {
      this.copyStatus.set('manual');
    }
  }

  ngOnInit(): void {
    void this.refresh();
  }

  protected async refresh(): Promise<void> {
    await this.run(async () => {
      const state = await this.api.telegramStatus();
      this.state.set(state);
      const invite = this.invite();
      // The database may round the server's expiry time to microseconds.
      if (!state.attempt || state.telegramId || !state.expiresAt ||
          (invite && Math.abs(Date.parse(invite.expiresAt) - Date.parse(state.expiresAt)) > 1)) {
        this.invite.set(null);
      }
    });
  }

  protected async start(): Promise<void> {
    await this.run(async () => {
      const invite = await this.api.beginTelegramLink();
      this.copyStatus.set('idle');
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
