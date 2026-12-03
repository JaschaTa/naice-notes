// deno test supabase/functions/  (run by `cd supabase/test && npm test`)
import { upstreamCode } from './upstream-code.ts'

function eq(actual: unknown, expected: unknown) {
  if (actual !== expected) throw new Error(`expected ${expected}\n     got ${actual}`)
}

Deno.test('upstream code keeps status and provider, never the message', () => {
  const body = { error: { code: 404, message: 'echo of the user request', metadata: { provider_name: 'Google Vertex', raw: 'secret' } } }
  eq(upstreamCode(404, body), 'upstream 404 Google Vertex')
})

Deno.test('upstream code without a body is the status alone', () => {
  eq(upstreamCode(502, null), 'upstream 502')
  eq(upstreamCode(429, { error: { metadata: { provider_name: 42 } } }), 'upstream 429')
})
