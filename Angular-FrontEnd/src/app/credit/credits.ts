import { DatePipe, DecimalPipe, TitleCasePipe } from '@angular/common';
import { Component, computed, inject, OnInit, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { CreditApi, creditError, CreditRequest, CreditSubmission, DecisionOutcome } from './credit-api';
import { CreditAuth } from './credit-auth';
import { TelegramLink } from './telegram-link';
import { CreditNotifications } from './credit-notifications';
import { CreditDashboard } from './credit-dashboard';

@Component({
  selector: 'app-credits',
  imports: [FormsModule, DatePipe, DecimalPipe, TitleCasePipe, TelegramLink, CreditDashboard, CreditNotifications],
  templateUrl: './credits.html',
  styleUrl: './credits.css',
})
export class Credits implements OnInit {
  protected readonly auth = inject(CreditAuth);
  private readonly api = inject(CreditApi);
  protected readonly requests = signal<CreditRequest[]>([]);
  protected readonly status = signal('');
  protected readonly visibleRequests = computed(() =>
    this.requests().filter(request => !this.status() || request.status === this.status()));
  protected readonly busy = signal(false);
  protected readonly error = signal('');
  protected readonly notice = signal('');
  protected readonly review = signal<CreditSubmission | null>(null);
  protected readonly deciding = signal<CreditRequest | null>(null);
  protected amount: number | null = null;
  protected durationMonths: number | null = null;
  protected reason = '';

  ngOnInit(): void {
    if (this.auth.user()) {
      void this.refresh();
    }
  }

  protected async signIn(): Promise<void> {
    await this.run(() => this.auth.login());
  }

  protected async refresh(): Promise<void> {
    const user = this.auth.user();
    if (user && (user.client || user.advisor)) {
      await this.run(async () => this.requests.set(await this.api.list(user.advisor)));
    }
  }

  protected reviewSubmission(): void {
    const { amount, durationMonths } = this;
    this.error.set('');
    this.notice.set('');
    if (amount === null || !/^\d{1,12}(\.\d{1,2})?$/.test(String(amount)) || amount < 0.01
        || durationMonths === null || !Number.isInteger(durationMonths)
        || durationMonths < 1 || durationMonths > 2147483647) {
      this.error.set('Enter a positive amount with up to two decimal places and a whole number of months.');
      return;
    }
    this.review.set({ amount, durationMonths });
  }

  protected async confirmSubmission(): Promise<void> {
    const submission = this.review();
    if (!submission) {
      return;
    }
    await this.run(async () => {
      const saved = await this.api.submit(submission);
      this.status.set('');
      this.requests.update(requests => [saved, ...requests]);
      this.notice.set(`Submitted. Your reference is ${saved.reference}.`);
      this.review.set(null);
      this.amount = null;
      this.durationMonths = null;
    });
  }

  protected startDecision(request: CreditRequest): void {
    this.reason = '';
    this.deciding.set(request);
  }

  protected async decide(outcome: DecisionOutcome): Promise<void> {
    const request = this.deciding();
    if (!request || !this.reason.trim()) {
      return;
    }
    await this.run(async () => {
      const saved = await this.api.decide(request.reference, outcome, this.reason.trim());
      this.requests.update(requests => requests.map(entry => entry.reference === saved.reference ? saved : entry));
      this.deciding.set(null);
      this.notice.set(`Request ${outcome.toLowerCase()}.`);
    });
  }

  private async run(action: () => Promise<void>): Promise<void> {
    if (this.busy()) {
      return;
    }
    this.busy.set(true);
    this.error.set('');
    this.notice.set('');
    try {
      await action();
    } catch (error) {
      this.error.set(creditError(error));
    } finally {
      this.busy.set(false);
    }
  }
}
