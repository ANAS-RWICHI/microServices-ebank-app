import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { CreditAuth } from './credit-auth';

export type DecisionOutcome = 'ACCEPTED' | 'REJECTED';

export interface CreditRequest {
  reference: string;
  clientUsername: string;
  amount: number;
  durationMonths: number;
  channel: 'ANGULAR' | 'TELEGRAM';
  submittedAt: string;
  status: 'PENDING' | DecisionOutcome;
  reason: string | null;
  decidedAt: string | null;
}

export interface CreditSubmission {
  amount: number;
  durationMonths: number;
}

export interface TelegramLinkState {
  configured: boolean;
  linked: boolean;
  attempt: string | null;
  telegramId: string | null;
  username: string | null;
  expiresAt: string | null;
}

export interface TelegramLinkStart {
  url: string;
  expiresAt: string;
}

export interface CreditNotification {
  eventId: string;
  reference: string;
  status: DecisionOutcome;
  decidedAt: string;
}

@Injectable({ providedIn: 'root' })
export class CreditApi {
  private readonly url = 'http://localhost:9999/CREDIT-SERVICE/credits';
  private readonly http = inject(HttpClient);
  private readonly auth = inject(CreditAuth);

  async list(advisor: boolean): Promise<CreditRequest[]> {
    const headers = await this.headers();
    return firstValueFrom(this.http.get<CreditRequest[]>(advisor ? this.url : this.url + '/mine', { headers }));
  }

  async submit(submission: CreditSubmission): Promise<CreditRequest> {
    const headers = await this.headers();
    return firstValueFrom(this.http.post<CreditRequest>(this.url, submission, { headers }));
  }

  async decide(reference: string, outcome: DecisionOutcome, reason: string): Promise<CreditRequest> {
    const headers = await this.headers();
    return firstValueFrom(this.http.post<CreditRequest>(
      `${this.url}/${reference}/decision`, { outcome, reason }, { headers },
    ));
  }

  async telegramStatus(): Promise<TelegramLinkState> {
    const headers = await this.headers();
    return firstValueFrom(this.http.get<TelegramLinkState>(this.url + '/telegram', { headers }));
  }

  async beginTelegramLink(): Promise<TelegramLinkStart> {
    const headers = await this.headers();
    return firstValueFrom(this.http.post<TelegramLinkStart>(this.url + '/telegram/link', null, { headers }));
  }

  async confirmTelegramLink(attempt: string): Promise<TelegramLinkState> {
    const headers = await this.headers();
    return firstValueFrom(this.http.post<TelegramLinkState>(this.url + '/telegram/confirm', { attempt }, { headers }));
  }

  async notifications(): Promise<CreditNotification[]> {
    const headers = await this.headers();
    return firstValueFrom(this.http.get<CreditNotification[]>(
      'http://localhost:9999/NOTIFICATION-SERVICE/notifications', { headers },
    ));
  }

  private async headers() {
    return { Authorization: `Bearer ${await this.auth.accessToken()}` };
  }
}

export function creditError(error: unknown): string {
  if (error instanceof HttpErrorResponse) {
    switch (error.status) {
      case 400: return 'Check the amount, duration, or decision reason and try again.';
      case 401: return 'Your session was rejected. Sign out and sign in again.';
      case 403: return 'Your account does not have permission for this action.';
      case 409: return 'This request already has a decision. Refresh to see it.';
      default: return 'The credit service could not complete the request. Try again.';
    }
  }
  return error instanceof Error ? error.message : 'Something went wrong. Try again.';
}
