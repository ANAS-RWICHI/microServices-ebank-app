import { TestBed } from '@angular/core/testing';
import { afterEach, vi } from 'vitest';
import { CreditApi } from './credit-api';
import { TelegramLink } from './telegram-link';

describe('Telegram link fallback', () => {
  afterEach(() => vi.unstubAllGlobals());

  it('copies the current private command and waits for explicit identity confirmation', async () => {
    const writeText = vi.fn().mockResolvedValue(undefined);
    vi.stubGlobal('navigator', { clipboard: { writeText } });
    const challenge = 'x'.repeat(43);
    const expiresAt = new Date(Date.now() + 600000).toISOString();
    const api = {
      telegramStatus: vi.fn().mockResolvedValue({ configured: true }),
      beginTelegramLink: async () => ({ url: 'https://t.me/DemoBot?start=' + challenge, expiresAt }),
      confirmTelegramLink: vi.fn(),
    };
    TestBed.configureTestingModule({ providers: [{ provide: CreditApi, useValue: api }] });
    const fixture = TestBed.createComponent(TelegramLink);
    const page = fixture.nativeElement as HTMLElement;
    const settle = async () => {
      await Promise.resolve();
      await fixture.whenStable();
    };
    const click = async (name: string) => {
      Array.from(page.querySelectorAll('button')).find(b => b.textContent.trim() === name)!.click();
      await settle();
    };
    fixture.detectChanges();
    await settle();
    await click('Link Telegram');
    await click('Copy /start command');
    expect(writeText).toHaveBeenCalledWith('/start ' + challenge);
    expect(page.textContent).not.toContain(challenge);
    writeText.mockRejectedValueOnce(new Error('Clipboard denied'));
    await click('Copy /start command');
    expect(page.querySelector('code')?.textContent).toBe('/start ' + challenge);
    api.telegramStatus.mockResolvedValue({ configured: true, attempt: 'one', telegramId: '101', expiresAt });
    window.dispatchEvent(new Event('focus'));
    await settle();
    expect(page.textContent).toContain('Confirm Telegram account');
    expect(page.textContent).not.toContain(challenge);
    expect(api.confirmTelegramLink).not.toHaveBeenCalled();
  });
});
