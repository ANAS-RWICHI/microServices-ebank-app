import { DatePipe } from '@angular/common';
import { Component, inject, OnInit, signal } from '@angular/core';
import { CreditApi, CreditNotification } from './credit-api';

@Component({
  selector: 'app-credit-notifications',
  imports: [DatePipe],
  styles: `
    ul { list-style:none; padding:0; max-height:380px; overflow:auto }
    li { display:grid; gap:6px; padding:14px 0; border-top:1px solid var(--line) }
    li:last-child { padding-bottom:0 }
    small { color:var(--muted) }
    .symbol { width:36px; height:36px; font-size:18px }
  `,
  template: `
    <section class="panel" aria-labelledby="notifications-heading">
      <div class="section-head">
        <h2 class="inline" id="notifications-heading"><i aria-hidden="true" class="symbol bi bi-bell"></i>Notifications</h2>
        <button class="icon-button" type="button" (click)="refresh()" [disabled]="loading()"
                aria-label="Refresh notifications" title="Refresh notifications">
          <i aria-hidden="true" class="bi bi-arrow-clockwise"></i>
        </button>
      </div>
      @if (error()) {
        <p role="alert">{{ error() }}</p>
      } @else if (loading()) {
        <p role="status">Loading notifications…</p>
      } @else {
        <ul>
          @for (item of notifications(); track item.eventId) {
            <li>
              <strong>Request {{ item.status.toLowerCase() }}</strong>
              <small class="break">{{ item.reference }}</small>
              <small>{{ item.decidedAt | date:'medium' }}</small>
            </li>
          } @empty {
            <li><p>No notifications yet. Decisions from your advisor will appear here.</p></li>
          }
        </ul>
      }
    </section>
  `,
})
export class CreditNotifications implements OnInit {
  private readonly api = inject(CreditApi);
  protected readonly notifications = signal<CreditNotification[]>([]);
  protected readonly loading = signal(false);
  protected readonly error = signal('');

  ngOnInit(): void {
    void this.refresh();
  }

  protected async refresh(): Promise<void> {
    this.loading.set(true);
    this.error.set('');
    try {
      this.notifications.set(await this.api.notifications());
    } catch {
      this.error.set('Credit notifications could not be loaded. Try refreshing in a moment.');
    } finally {
      this.loading.set(false);
    }
  }
}
