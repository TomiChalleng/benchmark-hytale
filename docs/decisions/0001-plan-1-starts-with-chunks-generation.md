# 0001: Plan 1 starts with the `chunks-generation` scenario

- **Date:** 2026-12-06
- **Status:** proposed and accepted with plan 1.

## Context

The build order in the design (section 10) started with a fake-player spike. Whether fake players can be created through the plugin API is risk 1 of the design: it is not confirmed.

## Decision

The first focused scenario is `chunks-generation`: generating a fixed set of new chunks. It needs no fake players. The feasibility of fake players is studied in Task 2 (reading the server code) and built in plan 2.

## Reason

We reach the noise test, which validates the whole benchmark, sooner and with fewer unknowns.

## Cost if wrong

If fake players turn out to be impossible, plan 2 will have to rethink the `network` and combined scenarios; but that would happen anyway if we started with them, only later.
