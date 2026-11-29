import { describe, expect, it } from 'vitest'
import { confirmsDelete, inviteCodeFromHash, inviteUrl } from './account.ts'

describe('invite links', () => {
  it('puts the code after the # of /invite/', () => {
    expect(inviteUrl('k3F9xQ2mT8vRk3F9xQ2mT8', 'https://naice-notes.com')).toBe('https://naice-notes.com/invite/#k3F9xQ2mT8vRk3F9xQ2mT8')
  })

  it('reads the code the invite page forwards', () => {
    expect(inviteCodeFromHash('#invite=k3F9xQ2mT8vR-_k3F9xQ2m')).toBe('k3F9xQ2mT8vR-_k3F9xQ2m')
  })

  it('ignores anything that is not a code', () => {
    expect(inviteCodeFromHash('')).toBeNull()
    expect(inviteCodeFromHash('#invite=')).toBeNull()
    expect(inviteCodeFromHash('#invite=short')).toBeNull()
    expect(inviteCodeFromHash('#invite=has space in it aaaaaaaaaa')).toBeNull()
    expect(inviteCodeFromHash('#k3F9xQ2mT8vRk3F9xQ2mT8')).toBeNull()
  })
})

describe('delete confirmation', () => {
  it('takes DELETE in any case, with stray spaces', () => {
    for (const t of ['DELETE', 'delete', 'Delete', ' Delete ']) expect(confirmsDelete(t)).toBe(true)
  })
  it('refuses anything else', () => {
    for (const t of ['', 'DELET', 'delete!', 'remove']) expect(confirmsDelete(t)).toBe(false)
  })
})
