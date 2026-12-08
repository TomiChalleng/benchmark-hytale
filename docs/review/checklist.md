# Review checklist

The checklist the user applies when reviewing each piece. It grows with the project.

- [ ] The tests were shown before the code, and seen failing.
- [ ] There is no Hypixel code or file in the change.
- [ ] Errors fail visibly, with a message that says what happened and where to look.
- [ ] A comparison never runs with fewer runs than planned.
- [ ] Every new metric declares whether "higher is better" or "lower is better".
- [ ] Numbers that are written out use `Locale.ROOT`.
- [ ] I can explain in my own words what the piece does.

Learned in plan 1:

- [ ] Every statistical figure the plan expects is checked by a simulation or an independent calculation (the plan's false-positive rates for 4 and 5 runs were wrong).
- [ ] A scenario's load is checked against the server: if a change with a known effect shows nothing, the scenario may be the limit (`inFlight: 8` hid the generator's threads).
- [ ] Values that depend on the machine (heap, chunks in flight) are fixed in the files, never derived inside the server: B could change them.
- [ ] Every condition that changes the measurement (governor, Turbo Boost, heap) is recorded in the report and warned about.
- [ ] Absolute numbers from different sessions are never compared; only A against B inside one report.
- [ ] A metric that is too noisy to judge is shown as `not judged`, not removed and not judged anyway.
