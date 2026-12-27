import { DecimalPipe } from '@angular/common';
import { Component, computed, input, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { CreditRequest } from './credit-api';

@Component({
  selector: 'app-credit-dashboard',
  imports: [FormsModule, DecimalPipe],
  styles: `
    .dates { display:flex; gap:14px; flex-wrap:wrap }
    .dates label { flex:1 }
    input { min-height:38px; padding:6px 10px }
    dl { display:grid; grid-template-columns:repeat(4,1fr); gap:12px }
    dl div { padding:16px; border-radius:12px; color:var(--muted); background:var(--paper) }
    dt { font-size:14px; font-weight:550 }
    dt i { margin-right:6px }
    dd { font-size:26px; font-weight:650; color:var(--ink) }
    .bi-hourglass { color:#9b6205 }
    .bi-check-circle { color:var(--teal) }
    .bi-x-circle { color:#bd4759 }
    @media(max-width:780px) {
      dl { grid-template-columns:repeat(2,1fr) }
      .dates { width:100% }
      .dates label { min-width:132px }
      dl div { padding:12px }
      dd { font-size:22px }
    }
  `,
  template: `
    <section class="panel" aria-labelledby="dashboard-heading">
      <div class="section-head">
        <h2 id="dashboard-heading">Request overview</h2>
        <div class="dates">
          <label>Submitted from<input type="date" id="submitted-from" [ngModel]="from()" (ngModelChange)="from.set($event)"></label>
          <label>Submitted through<input type="date" id="submitted-through" [ngModel]="through()" (ngModelChange)="through.set($event)"></label>
        </div>
      </div>
      @if (invalidRange()) {
        <p role="alert">The end date must be on or after the start date.</p>
      } @else {
        <dl>
          <div><dt><i aria-hidden="true" class="bi bi-hourglass"></i>Pending</dt><dd>{{ metrics().pending }}</dd></div>
          <div><dt><i aria-hidden="true" class="bi bi-check-circle"></i>Accepted</dt><dd>{{ metrics().accepted }}</dd></div>
          <div><dt><i aria-hidden="true" class="bi bi-x-circle"></i>Rejected</dt><dd>{{ metrics().rejected }}</dd></div>
          <div>
            <dt><i aria-hidden="true" class="bi bi-clock"></i>Avg. decision time</dt>
            <dd>
              @if (metrics().average !== null) { {{ metrics().average | number:'1.0-2' }} min } @else { — }
            </dd>
          </div>
        </dl>
      }
    </section>
  `,
})
export class CreditDashboard {
  readonly requests = input.required<CreditRequest[]>();
  protected readonly from = signal('');
  protected readonly through = signal('');
  protected readonly invalidRange = computed(() => this.from() && this.through() && this.from() > this.through());
  protected readonly metrics = computed(() => {
    const start = this.from() ? new Date(this.from() + 'T00:00:00').getTime() : -Infinity;
    const end = this.through() ? new Date(this.through() + 'T00:00:00') : null;
    if (end) {
      end.setDate(end.getDate() + 1);
    }
    const endExclusive = end?.getTime() ?? Infinity;
    const totals = { pending: 0, accepted: 0, rejected: 0 };
    let minutes = 0;
    let decided = 0;
    for (const request of this.requests()) {
      const submittedAt = Date.parse(request.submittedAt);
      if (submittedAt < start || submittedAt >= endExclusive) {
        continue;
      }
      switch (request.status) {
        case 'PENDING': totals.pending++; break;
        case 'ACCEPTED': totals.accepted++; break;
        case 'REJECTED': totals.rejected++; break;
      }
      if (request.decidedAt) {
        minutes += (Date.parse(request.decidedAt) - submittedAt) / 60000;
        decided++;
      }
    }
    return { ...totals, average: decided ? minutes / decided : null };
  });
}
