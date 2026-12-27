import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Accounts } from './account';

describe('Accounts', () => {
  it('offers a retry, formats balances and filters by type', async () => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    const fixture = TestBed.createComponent(Accounts);
    const page = fixture.nativeElement as HTMLElement;
    const http = TestBed.inject(HttpTestingController);
    const url = 'http://localhost:9999/EBANK-SERVICE/accounts';
    fixture.detectChanges();
    http.expectOne(url).flush(null, { status: 503, statusText: 'Unavailable' });
    await Promise.resolve();
    await fixture.whenStable();
    page.querySelector<HTMLButtonElement>('[role=alert] button')!.click();
    http.expectOne(url).flush([
      { id: 'A1', type: 'SAVINGS', balance: 100.1 },
      { id: 'A2', type: 'CURRENT', balance: 2030.41 },
    ]);
    await Promise.resolve();
    await fixture.whenStable();
    expect(page.textContent).toContain('2,030.41');
    const search = page.querySelector('input')!;
    search.value = 'savings';
    search.dispatchEvent(new Event('input'));
    await Promise.resolve();
    await fixture.whenStable();
    expect(page.textContent).toContain('100.10');
    expect(page.textContent).not.toContain('A2');
    http.verify();
  });
});
