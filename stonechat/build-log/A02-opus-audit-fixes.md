# A02 Fixes for the medium findings of audit A02 (M0 to F01)

Status: in progress
Date: 2026-12-23
Branch and pull request: `claude/project-thread-emx5j9`
Upstream base: Element X v26.11.1 (`stonechat` at `266377d58`, F01)

## Result

Audit A02 read the whole of Stonechat's own code at `266377d58` and found nine medium and 35 low findings, none high. The owner asked for the nine medium ones. The numbers are the audit's.

| Finding | What was done |
|---|---|
| 19, the PIN screen can be captured in debug builds | Fixed. `FLAG_SECURE` is on in every build. The reason it was off is known now (see Decisions). |

## How it was verified

## Changes

## Decisions

- **19, why flow 15 typed a wrong PIN.** Maestro 1.39.0 taps a second time when a tap seems to change nothing: neither the element tree nor a screenshot is different (`retryTapIfNoChange`, on unless a flow says no; read in the byte code of `maestro-client` and `maestro-orchestra` 1.39.0). The keypad's four dots have no text, so only the screenshot could show the change, and a secure window gives none. So 2, 5, 8, 0 became 2, 2, 5, 5. The in-app PIN check passed because it is a text field, whose text is in the tree. The keypad taps now say `retryTapIfNoChange: false`.

## Problems and open questions for the Director

## For the next hand test

## Handoff
