/// <reference types="vite-plugin-pwa/client" />

declare const __APP_VERSION__: string
/** LEGAL_EMAIL at build time (already public on the Impressum); empty when the build has none. */
declare const __CONTACT_EMAIL__: string

interface ImportMetaEnv {
  readonly VITE_SUPABASE_URL?: string
  readonly VITE_SUPABASE_ANON_KEY?: string
}
