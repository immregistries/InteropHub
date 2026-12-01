# Task: Registration Terms for Accounts Created on Someone's Behalf

**Status:** Proposed task, not yet scheduled (split out of `docs/tasks/universal-person-picker.md`, decision 2, 2026-11-30)

## Problem

Several screens create an InteropHub account for someone else: meeting attendance check-in today (`EsMeetingAttendanceServlet`, via `AuthService.registerUser`), and the universal person picker next (followers, topic space members, later review round reviewers). These accounts are ACTIVE with `emailVerified=false`.

When that person later signs in, `SendWelcomeEmailServlet` finds an existing `User` and skips the profile and registration-terms form. So they never accept the registration legal terms (`LegalTerm` scope REGISTRATION/BOTH) that a self-registered user accepts.

## Goal

The first time such a person signs in, they see the registration terms (and can fill in any missing profile fields) once, before they continue. People who already accepted are not asked again.

## Points to settle

- Where to check: after the magic link is redeemed (the sign-in landing), rather than in every servlet.
- What counts as "accepted": any `LegalTermAcceptance` for each currently active, required REGISTRATION/BOTH term. Decide whether a new version of a term asks everyone again (probably a separate question; start with "no acceptance on record").
- Existing accounts created by attendance: they get the same prompt on their next sign-in.
- External sign-in flows (`externalAuthRequest`) must resume after the terms form.
