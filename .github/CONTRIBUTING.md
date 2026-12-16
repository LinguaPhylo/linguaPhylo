# Contributing to LPhy

Thank you for contributing. These guidelines keep changes easy to track and review.

## Start with an issue

Every pull request should solve a GitHub issue. Before you open a PR, open an issue that describes the
problem or the feature, then link the PR to it. The issue records *why* a change was made; the PR
records *how*.

- One issue can be solved by several PRs, and one PR can solve a few small, related issues.
- No issue is needed for a typo or documentation fix, or a dependency bump. A maintainer marks such
  a PR with the `no-issue` label.

## Link the PR to its issue

In the PR description, write one of:

- `Closes #123` (or `Fixes #123`): the PR solves the issue, and merging it closes the issue.
- `Refs #123`: the PR is one part of the issue, which stays open.

The PR template has a place for this. A check on every PR reports when the link is missing.

## Test your change

- `mvn clean verify` passes.
- **A bug fix comes with at least one unit test that fails without the fix.** The issue's minimal
  script is usually a good start. If a test isn't practical, e.g. for GUI code, say why in the PR,
  and a reviewer decides.
- A new feature comes with tests for it.

A check on every PR warns when code under `src/main` changes but nothing under `src/test` does.
The warning never fails the check. A maintainer can mark a PR that needs no test with the
`no-test-needed` label.

## Describe behaviour changes

Say in the PR if it changes what existing scripts produce, e.g. different simulated values for
the same seed, a renamed argument, or a removed generator. These go into the release notes.

## Keep the PR focused

- Branch from `master`.
- Keep the PR to its issue: unrelated clean-ups go into their own PR.

See also the [developer note](../DEV_NOTE.md).
