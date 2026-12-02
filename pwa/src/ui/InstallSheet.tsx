import { ShareIcon } from './icons.tsx'
import { Sheet } from './Sheet.tsx'

/**
 * How to add the app on iPhone and iPad, where Safari can't be asked to. No "Safari" in it: Chrome
 * on iOS has the same Share → Add to Home Screen. Share sits in the ⋯ menu in newer Safari
 * layouts and in the bar in others, so step 1 names both. `signedIn`: the home-screen app has its
 * own storage, so whoever is signed in here signs in once more there.
 */
export function InstallSteps({ signedIn }: { signedIn: boolean }) {
  return (
    <ol class="install-steps">
      <li>Tap <strong>Share</strong> <span class="inline-icon"><ShareIcon /></span>. On newer iPhones it's in the <strong>⋯</strong> menu.</li>
      <li>Scroll down and tap <strong>Add to Home Screen</strong>.</li>
      <li>Open Naice Notes from the new icon and sign in {signedIn ? 'once more' : 'there'}.</li>
    </ol>
  )
}

export function InstallSheet({ onClose }: { onClose: () => void }) {
  return (
    <Sheet onClose={onClose} label="Add to your home screen">
      <h2>Add to your home screen</h2>
      <p class="sub">Naice Notes then opens like an app: full screen, one tap away.</p>
      <InstallSteps signedIn />
      <p class="install-note">The app on your home screen keeps its own sign-in, so you only do this once.</p>
      <div class="sheet-actions">
        <button class="btn" onClick={onClose}>Got it</button>
      </div>
    </Sheet>
  )
}
