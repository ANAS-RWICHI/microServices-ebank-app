import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { CreditAuth } from '../credit/credit-auth';
import { Accounts } from './account';

describe('Accounts', () => {
  const url = 'http://localhost:9999/EBANK-SERVICE/accounts';

  async function render(role: 'advisor' | 'client' | 'guest') {
    const auth = {
      user: () => role === 'guest' ? null : { advisor: role === 'advisor', client: role === 'client' },
      accessToken: async () => 'demo-token',
    };
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), { provide: CreditAuth, useValue: auth }],
    });
    const fixture = TestBed.createComponent(Accounts);
    const page = fixture.nativeElement as HTMLElement;
    const http = TestBed.inject(HttpTestingController);
    const settle = async () => {
      await Promise.resolve();
      await fixture.whenStable();
    };
    fixture.detectChanges();
    await settle();
    return { page, http, settle };
  }

  it('never requests account data for guests', async () => {
    const { page, http } = await render('guest');
    expect(page.textContent).toContain('Sign in');
    expect(page.querySelector('table')).toBeNull();
    http.verify();
  });

  it('requests only the signed-in client’s accounts and shows their name', async () => {
    const { page, http, settle } = await render('client');
    const request = http.expectOne(url + '/mine');
    expect(request.request.headers.get('Authorization')).toBe('Bearer demo-token');
    request.flush([{ id: 'A1', customer: { name: 'John' }, customerId: 1 }]);
    await settle();
    expect(page.textContent).toContain('My accounts');
    expect(page.textContent).toContain('John');
    expect(page.textContent).toContain('Client #1');
    http.verify();
  });

  it('allows advisors to retry and filter the directory by client name', async () => {
    const { page, http, settle } = await render('advisor');
    http.expectOne(url).flush(null, { status: 503, statusText: 'Unavailable' });
    await settle();
    page.querySelector<HTMLButtonElement>('[role=alert] button')!.click();
    await Promise.resolve();
    const request = http.expectOne(url);
    expect(request.request.headers.get('Authorization')).toBe('Bearer demo-token');
    request.flush([
      { id: 'A1', type: 'SAVINGS', balance: 100.1, customer: { name: 'John' } },
      { id: 'A2', type: 'CURRENT', balance: 2030.41, customer: { name: 'Jane' } },
    ]);
    await settle();
    expect(page.textContent).toContain('2,030.41');
    expect(page.textContent).toContain('Client accounts');
    const search = page.querySelector('input')!;
    search.value = 'JOHN';
    search.dispatchEvent(new Event('input'));
    await settle();
    expect(page.textContent).toContain('100.10');
    expect(page.textContent).not.toContain('Jane');
    http.verify();
  });
});
