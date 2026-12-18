import { DatePipe } from '@angular/common';
import { Component, inject, OnInit, signal } from '@angular/core';
import { CreditApi, CreditNotification } from './credit-api';

@Component({
  selector: 'app-credit-notifications',
  imports: [DatePipe],
  template: `
    <section class="card mb-4" aria-labelledby="notifications-heading">
      <div class="card-body">
        <div class="d-flex align-items-center justify-content-between gap-2 mb-3">
          <h2 class="h5 mb-0" id="notifications-heading">Credit notifications</h2>
          <button class="btn btn-sm btn-outline-secondary" type="button" (click)="refresh()" [disabled]="loading()">
            Refresh notifications
          </button>
        </div>
        @if (error()) {
          <p class="mb-0" role="alert">{{ error() }}</p>
        } @else if (loading()) {
          <p class="mb-0" role="status">Loading notifications…</p>
        } @else {
          <ul class="list-group list-group-flush">
            @for (item of notifications(); track item.eventId) {
              <li class="list-group-item px-0 text-break">
                Request {{ item.reference }} was {{ item.status.toLowerCase() }}.
                <span class="d-block small text-body-secondary">{{ item.decidedAt | date:'medium' }}</span>
              </li>
            } @empty {
              <li class="list-group-item px-0">No credit notifications yet.</li>
            }
          </ul>
        }
      </div>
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
