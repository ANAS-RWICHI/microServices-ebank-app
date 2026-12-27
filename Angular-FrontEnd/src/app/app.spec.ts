import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { App } from './app';
import { CreditAuth } from './credit/credit-auth';

describe('E-Bank navigation', () => {
  it('keeps the account directory out of guest navigation', async () => {
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        { provide: CreditAuth, useValue: { user: () => null, unavailable: () => false } },
      ],
    });
    const fixture = TestBed.createComponent(App);
    fixture.detectChanges();
    const page = fixture.nativeElement as HTMLElement;
    expect(page.querySelector('nav a[href="/credits"]')?.textContent).toContain('Credit requests');
    expect(page.querySelector('nav a[href="/account"]')).toBeNull();
    expect(page.querySelector('header')?.textContent).toContain('Sign in');
  });
});
