import { describe, expect, test } from 'vitest'
import { errorTimeText, lastActiveText, renderDashboard, usd } from './dashboard.ts'
import { toCredit, toOverview, type Data } from './data.ts'

const NOW = new Date('2026-12-03T10:00:00Z')  // 11:00 in Berlin

const overview = toOverview({
  accounts: '23', new_7d: 14, active_7d: 17, db_bytes: 41 * 1024 * 1024, errors_7d: 3, errors_24h: 0,
  notes_per_day: [{ day: '2026-12-02', n: 38 }, { day: '2026-12-03', n: 44 }],
})
const full: Data = {
  db: {
    overview,
    accounts: [{ email: '<img src=x onerror=alert(1)>', joined: new Date('2026-11-11T09:00:00Z'), lastActive: NOW, notes: 74 }],
    errors: [{ at: new Date('2026-12-03T08:00:00Z'), fn: 'voice-notes', status: 502, code: 'upstream 429 <b>' }],
  },
  credit: toCredit({ usage_monthly: 0.014736, limit: 50 }, { total_credits: 5.019550649, total_usage: 0.168954099 }),
}

describe('renderDashboard', () => {
  test('shows the numbers', () => {
    const html = renderDashboard(full, 'admin@example.com', 'NONCE', NOW)
    expect(html).toContain('<div class="value">23</div>')
    expect(html).toContain('+14</span> this week')
    expect(html).toContain('74% of accounts')
    expect(html).toContain('AI spend in December')
    expect(html).toContain('<div class="value">$0.015</div>')
    expect(html).toContain('<b>$4.85</b> left of $5.02')  // balance = bought - used
    expect(html).not.toContain('$50')                    // the key's own cap isn't shown
    expect(html).not.toContain('Getting low')            // 3% used
    expect(html).toContain('<b>41 MB</b> of 500 MB')
    expect(html).toContain('Nothing failing now')
  })

  test('escapes everything that comes from data', () => {
    const html = renderDashboard(full, 'a"><script>x</script>@example.com', 'NONCE', NOW)
    expect(html).not.toContain('<img src=x')
    expect(html).toContain('&lt;img src=x onerror=alert(1)&gt;')
    expect(html).toContain('upstream 429 &lt;b&gt;')
    expect(html).not.toContain('<script>x</script>')
  })

  test('the chart data cannot close its script tag', () => {
    const evil = { ...full, db: { ...full.db!, overview: { ...overview, notesPerDay: [{ day: '</script><script>alert(1)//', n: 1 }] } } }
    const html = renderDashboard(evil, 'admin@example.com', 'NONCE', NOW)
    expect(html).not.toContain('</script><script>alert(1)')
    expect(html).toContain('\\u003c/script>')
  })

  test('only scripts and styles with the nonce', () => {
    const html = renderDashboard(full, 'admin@example.com', 'NONCE', NOW)
    const executable = html.match(/<script(?![^>]*application\/json)[^>]*>/g) ?? []
    expect(executable.length).toBe(1)
    expect(executable.every((t) => t.includes('nonce="NONCE"'))).toBe(true)
    expect((html.match(/<style[^>]*>/g) ?? []).every((t) => t.includes('nonce="NONCE"'))).toBe(true)
    expect(html).not.toMatch(/<[^>]*\son[a-z]+=/)  // no inline handlers, the CSP would block them
  })

  test('each source fails alone', () => {
    const noDb = renderDashboard({ db: null, credit: full.credit }, 'admin@example.com', 'N', NOW)
    expect(noDb).toContain('Accounts unavailable right now.')
    expect(noDb).toContain('$0.015')
    const noCredit = renderDashboard({ db: full.db, credit: null }, 'admin@example.com', 'N', NOW)
    expect(noCredit).toContain('OpenRouter unavailable')
    expect(noCredit).toContain('<b>41 MB</b>')
  })
})

describe('OpenRouter credit', () => {
  test('small amounts keep three decimals', () => {
    expect(usd(0.014736)).toBe('$0.015')
    expect(usd(0)).toBe('$0.00')
    expect(usd(4.8506)).toBe('$4.85')
  })

  test('the balance turns yellow below 30% and red below 10%', () => {
    const at = (balance: number) => renderDashboard({ db: full.db, credit: { usageMonth: 1, bought: 10, balance } }, 'a@example.com', 'N', NOW)
    expect(at(4)).not.toContain('Getting low')
    expect(at(2.5)).toContain('Getting low')
    expect(at(0.5)).toContain('Almost empty')
  })

  test('a missing number leaves the balance out instead of guessing', () => {
    expect(toCredit({ usage_monthly: 0.01 }, { total_credits: 5 }).balance).toBeNull()
    expect(toCredit({}, { total_credits: 1, total_usage: 2 }).balance).toBe(0)
  })
})

describe('date texts (Berlin days)', () => {
  test('last active', () => {
    expect(lastActiveText(null, NOW)).toBe('Never')
    expect(lastActiveText(new Date('2026-12-02T23:30:00Z'), NOW)).toBe('Today')       // 00:30 on the 3rd in Berlin
    expect(lastActiveText(new Date('2026-12-02T22:30:00Z'), NOW)).toBe('Yesterday')
    expect(lastActiveText(new Date('2026-11-30T12:00:00Z'), NOW)).toBe('3 days ago')
    expect(lastActiveText(new Date('2026-11-20T12:00:00Z'), NOW)).toBe('20 Nov')
  })

  test('error time', () => {
    expect(errorTimeText(new Date('2026-12-03T09:58:00Z'), NOW)).toBe('2 min ago')
    expect(errorTimeText(new Date('2026-12-03T08:00:00Z'), NOW)).toBe('2 h ago')
    expect(errorTimeText(new Date('2026-12-01T08:02:00Z'), NOW)).toBe('1 Dec, 09:02')
  })
})
