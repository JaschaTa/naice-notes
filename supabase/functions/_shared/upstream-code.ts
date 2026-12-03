// Pure, so it can be tested without the npm imports of log-error.ts.
/** "upstream 404 Google Vertex": status and provider name of an OpenRouter error, nothing more. */
export function upstreamCode(status: number, body: unknown): string {
  const provider = (body as { error?: { metadata?: { provider_name?: unknown } } } | null)?.error?.metadata?.provider_name
  return `upstream ${status}${typeof provider === 'string' ? ' ' + provider.slice(0, 40) : ''}`
}
