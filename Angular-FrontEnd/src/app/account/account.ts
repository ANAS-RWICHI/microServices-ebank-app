import { Component, computed, inject, OnInit, signal } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { DatePipe, DecimalPipe, TitleCasePipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { firstValueFrom } from 'rxjs';
import { Account } from './account.model';
import { CreditAuth } from '../credit/credit-auth';

@Component({
  selector: 'app-account',
  imports: [FormsModule, DatePipe, DecimalPipe, TitleCasePipe],
  templateUrl: './account.html',
  styleUrl: './account.css',
})
export class Accounts implements OnInit {
  private readonly http = inject(HttpClient);
  protected readonly auth = inject(CreditAuth);
  private readonly accounts = signal<Account[]>([]);
  protected readonly loading = signal(false);
  protected readonly failed = signal(false);
  protected readonly search = signal('');
  protected readonly filtered = computed(() => {
    const query = this.search().trim().toLowerCase();
    return this.accounts().filter(account =>
      [account.customer?.name, account.id, account.customerId, account.type].some(value =>
        String(value ?? '').toLowerCase().includes(query)));
  });

  ngOnInit(): void {
    void this.refresh();
  }

  protected async refresh(): Promise<void> {
    const user = this.auth.user();
    if (!user?.advisor && !user?.client) return;
    this.loading.set(true);
    this.failed.set(false);
    try {
      const url = 'http://localhost:9999/EBANK-SERVICE/accounts' + (user.advisor ? '' : '/mine');
      const headers = { Authorization: `Bearer ${await this.auth.accessToken()}` };
      this.accounts.set(await firstValueFrom(this.http.get<Account[]>(url, { headers })));
    } catch {
      this.failed.set(true);
    } finally {
      this.loading.set(false);
    }
  }
}
