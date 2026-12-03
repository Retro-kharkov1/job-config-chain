// Chromium reports a response header it ignores as a console error. On a plain-http origin such as the compose
// host jenkins:8080 it ignores Cross-Origin-Opener-Policy, so every page logs this notice; the page itself works.
// Only this notice is allowed through the console-error check; any other console error still fails the test.
const BENIGN_CONSOLE_PATTERNS: RegExp[] = [/Cross-Origin-Opener-Policy header has been ignored/];

export function isBenignConsoleText(text: string): boolean {
  return BENIGN_CONSOLE_PATTERNS.some((pattern) => pattern.test(text));
}
