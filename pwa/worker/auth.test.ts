import { beforeAll, describe, expect, test } from 'vitest'
import { createLocalJWKSet, exportJWK, generateKeyPair, SignJWT, type JWTVerifyGetKey } from 'jose'
import { adminEmail, type AuthEnv } from './auth.ts'

const TEAM = 'team.cloudflareaccess.com'
const AUD = 'aud-tag'
const env: AuthEnv = { ACCESS_TEAM_DOMAIN: TEAM, ACCESS_AUD: AUD, ADMIN_EMAILS: 'Admin@Example.com, second@example.com' }

let keys: JWTVerifyGetKey
let sign: (claims?: Record<string, unknown>, opts?: { iss?: string; aud?: string; exp?: string | number }) => Promise<string>
let foreignSign: () => Promise<string>
let signingKey: CryptoKey

beforeAll(async () => {
  const ours = await generateKeyPair('RS256')
  const theirs = await generateKeyPair('RS256')
  signingKey = ours.privateKey
  const jwk = { ...(await exportJWK(ours.publicKey)), kid: 'k1', alg: 'RS256' }
  keys = createLocalJWKSet({ keys: [jwk] })
  sign = (claims = { email: 'admin@example.com' }, opts = {}) =>
    new SignJWT(claims).setProtectedHeader({ alg: 'RS256', kid: 'k1' })
      .setIssuer(opts.iss ?? `https://${TEAM}`).setAudience(opts.aud ?? AUD)
      .setIssuedAt().setExpirationTime(opts.exp ?? '1h').sign(ours.privateKey)
  foreignSign = () =>
    new SignJWT({ email: 'admin@example.com' }).setProtectedHeader({ alg: 'RS256', kid: 'k1' })
      .setIssuer(`https://${TEAM}`).setAudience(AUD).setIssuedAt().setExpirationTime('1h').sign(theirs.privateKey)
})

const req = (token?: string, extra: Record<string, string> = {}, url = 'https://naice-notes.com/admin') =>
  new Request(url, { headers: { ...(token ? { 'cf-access-jwt-assertion': token } : {}), ...extra } })

describe('adminEmail', () => {
  test('a valid pass for a listed email lets in, case-insensitively', async () => {
    expect(await adminEmail(req(await sign()), env, keys)).toBe('admin@example.com')
    expect(await adminEmail(req(await sign({ email: 'SECOND@example.com' })), env, keys)).toBe('second@example.com')
  })

  test('the team domain may be given with scheme and slash', async () => {
    expect(await adminEmail(req(await sign()), { ...env, ACCESS_TEAM_DOMAIN: `https://${TEAM}/` }, keys)).toBe('admin@example.com')
  })

  test('no pass, or no config, is not admin', async () => {
    expect(await adminEmail(req(), env, keys)).toBeNull()
    expect(await adminEmail(req(await sign()), { ...env, ACCESS_AUD: '' }, keys)).toBeNull()
    expect(await adminEmail(req(await sign()), { ...env, ACCESS_TEAM_DOMAIN: undefined }, keys)).toBeNull()
    expect(await adminEmail(req(await sign()), { ...env, ADMIN_EMAILS: '' }, keys)).toBeNull()
  })

  test('a pass for another Access app, another team, or expired is refused', async () => {
    expect(await adminEmail(req(await sign(undefined, { aud: 'other-app' })), env, keys)).toBeNull()
    expect(await adminEmail(req(await sign(undefined, { iss: 'https://evil.cloudflareaccess.com' })), env, keys)).toBeNull()
    expect(await adminEmail(req(await sign(undefined, { exp: Math.floor(Date.now() / 1000) - 60 })), env, keys)).toBeNull()
  })

  test('a pass signed with another key, or tampered with, is refused', async () => {
    expect(await adminEmail(req(await foreignSign()), env, keys)).toBeNull()
    const [h, , s] = (await sign()).split('.')
    const forged = Buffer.from(JSON.stringify({ email: 'admin@example.com', iss: `https://${TEAM}`, aud: AUD, exp: 9e9 })).toString('base64url')
    expect(await adminEmail(req(`${h}.${forged}.${s}`), env, keys)).toBeNull()
  })

  test('a pass without an expiry is refused', async () => {
    const noExp = new SignJWT({ email: 'admin@example.com' }).setProtectedHeader({ alg: 'RS256', kid: 'k1' })
      .setIssuer(`https://${TEAM}`).setAudience(AUD).setIssuedAt()
    expect(await adminEmail(req(await noExp.sign(signingKey)), env, keys)).toBeNull()
  })

  test('a valid pass for an email not on the list is refused', async () => {
    expect(await adminEmail(req(await sign({ email: 'someone@example.com' })), env, keys)).toBeNull()
    expect(await adminEmail(req(await sign({})), env, keys)).toBeNull()
  })

  test('the dev bypass needs loopback and localhost, and the flag', async () => {
    const dev = { ...env, ADMIN_DEV_BYPASS: '1' }
    expect(await adminEmail(req(undefined, { 'cf-connecting-ip': '127.0.0.1' }, 'http://localhost:8787/admin'), dev, keys)).toBe('dev@localhost')
    expect(await adminEmail(req(undefined, { 'cf-connecting-ip': '203.0.113.7' }, 'http://localhost:8787/admin'), dev, keys)).toBeNull()
    expect(await adminEmail(req(undefined, { 'cf-connecting-ip': '127.0.0.1' }), dev, keys)).toBeNull()
    expect(await adminEmail(req(undefined, { 'cf-connecting-ip': '127.0.0.1' }, 'http://localhost:8787/admin'), env, keys)).toBeNull()
  })
})
