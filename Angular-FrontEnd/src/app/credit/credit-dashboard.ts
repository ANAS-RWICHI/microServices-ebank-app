import { DecimalPipe } from '@angular/common';
import { Component, computed, input, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { CreditRequest } from './credit-api';

@Component({
  selector: 'app-credit-dashboard',
  imports: [FormsModule, DecimalPipe],
  template: `
    <section class="card mb-4" aria-labelledby="dashboard-heading">
      <div class="card-body">
        <h2 class="h5 mb-3" id="dashboard-heading">Advisor dashboard</h2>
        <div class="row g-3 mb-3">
          <div class="col-sm-6 col-lg-3">
            <label class="form-label" for="submitted-from">Submitted from</label>
            <input class="form-control" type="date" id="submitted-from" [ngModel]="from()" (ngModelChange)="from.set($event)">
          </div>
          <div class="col-sm-6 col-lg-3">
            <label class="form-label" for="submitted-through">Submitted through</label>
            <input class="form-control" type="date" id="submitted-through" [ngModel]="through()" (ngModelChange)="through.set($event)">
          </div>
        </div>
        @if (invalidRange()) {
          <p role="alert">The end date must be on or after the start date.</p>
        } @else {
          <dl class="row row-cols-2 row-cols-md-4 g-3 mb-0">
            <div class="col"><dt>Pending</dt><dd class="h4 mb-0">{{ metrics().pending }}</dd></div>
            <div class="col"><dt>Accepted</dt><dd class="h4 mb-0">{{ metrics().accepted }}</dd></div>
            <div class="col"><dt>Rejected</dt><dd class="h4 mb-0">{{ metrics().rejected }}</dd></div>
            <div class="col">
              <dt>Average time to decision</dt>
              <dd class="h4 mb-0">
                @if (metrics().average !== null) {
                  {{ metrics().average | number:'1.0-2' }} min
                } @else {
                  —
                }
              </dd>
            </div>
          </dl>
        }
      </div>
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
