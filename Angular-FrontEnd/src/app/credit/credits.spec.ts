import { TestBed } from '@angular/core/testing';
import { vi } from 'vitest';
import { CreditAuth } from './credit-auth';
import { CreditApi } from './credit-api';
import { Credits } from './credits';

describe('Credit workspace', () => {
  const pending = {
    amount: 3500.50, durationMonths: 12, status: 'PENDING', channel: 'ANGULAR',
    reference: 'reference-1', clientUsername: 'client-demo', submittedAt: '2026-01-01T12:00:00Z',
  };

  async function render(advisor: boolean) {
    const api = {
      list: async () => advisor ? [pending] : [],
      telegramStatus: async () => ({ configured: false }),
      notifications: async () => [],
      submit: vi.fn().mockResolvedValue(pending),
      decide: vi.fn().mockResolvedValue({ ...pending, status: 'ACCEPTED', reason: 'Reviewed' }),
    };
    TestBed.configureTestingModule({
      providers: [
        { provide: CreditAuth, useValue: { user: () => ({ advisor, client: !advisor }) } },
        { provide: CreditApi, useValue: api },
      ],
    });
    const fixture = TestBed.createComponent(Credits);
    const page = fixture.nativeElement as HTMLElement;
    const settle = async () => {
      await Promise.resolve();
      await fixture.whenStable();
    };
    const button = (name: string) => Array.from(page.querySelectorAll('button'))
      .find(element => element.textContent.trim() === name)!;
    const fill = (selector: string, value: string) => {
      const field = page.querySelector<HTMLInputElement>(selector)!;
      field.value = value;
      field.dispatchEvent(new Event('input'));
    };
    fixture.detectChanges();
    await settle();
    return { api, page, settle, button, fill };
  }

  it('submits only after confirmation and displays the new reference', async () => {
    const { api, page, settle, button, fill } = await render(false);
    expect(page.textContent).not.toContain('Advisor queue');
    fill('#amount', '3500.50');
    fill('#duration', '12');
    await settle();
    button('Review request').click();
    await settle();
    expect(api.submit).not.toHaveBeenCalled();
    expect(page.textContent).toContain('3,500.50');
    button('Confirm submission').click();
    await settle();
    expect(api.submit).toHaveBeenCalledWith({ amount: 3500.5, durationMonths: 12 });
    expect(page.querySelector('article')?.textContent).toContain(pending.reference);
  });

  it('requires a decision reason and removes the action after acceptance', async () => {
    const { api, page, settle, button, fill } = await render(true);
    expect(page.querySelector('#amount')).toBeNull();
    button('Decide').click();
    await settle();
    expect(button('Accept').disabled).toBe(true);
    expect(button('Reject').disabled).toBe(true);
    fill('#reason', 'Reviewed');
    await settle();
    button('Accept').click();
    await settle();
    expect(api.decide).toHaveBeenCalledWith(pending.reference, 'ACCEPTED', 'Reviewed');
    expect(page.querySelector('article')?.textContent).toContain('Reviewed');
    expect(button('Decide')).toBeUndefined();
    const filter = page.querySelector('select')!;
    filter.value = 'PENDING';
    filter.dispatchEvent(new Event('change'));
    await settle();
    expect(page.textContent).toContain('No matching requests');
  });
});
