# Alpha22 report: local verification

## Contract

- Calendar week (Monday–Sunday), month, year, or a custom inclusive date span. The custom span allows one day and up to five years. The previous/current/next controls move the calendar anchor; no fixed millisecond arithmetic is used.
- The report uses the same finished/non-trashed diary-date and valid non-warm-up effort helpers as the Stats charts. Stored diary zone takes precedence. Old persisted effort zones are retained where available; an explicit fallback zone is labelled only when a report uses it. An active workout, a planned workout, and a trashed workout are not included. A completed workout with no work sets is still a recorded workout.
- Counts are saved facts: one complex parent counts as one work set, while its stage repetitions are summed. Posted distance and typed/legacy hold or other typed time remain metres/seconds, not repetitions or estimates of workout length. A dash means no recorded value, not zero. Missing chart values get a table entry but no chart marker; the marker for a partial sum is hollow. Charts show only dated observations, with no synthetic trend line.
- Diary totals and dates are the initial selection. Additional workout chart families can be filtered separately. Body measurements, nutrition/water, recovery/RP, and user-entered workout/exercise names are separate opt-ins. Body units, side and model version follow the Stats chart projection without mixing cohorts. Notes, profile fields, meal/product labels, source metadata and IDs do not enter the report, even when private sections are selected.
- The app builds one in-memory redacted snapshot for the visible preview and explicit UTF-8 HTML save. Changing the journal does not replace an already previewed download; return to settings and preview again to refresh it. The parent opens Android CreateDocument only after pressing Save. The document has inline styles and static SVG only, no network dependencies, forms, or scripts. The app does not automatically send or share it.
- Large outputs are rejected with a request to shorten the interval or reduce sections, not silently truncated. The current limits are 500 chart series, 45,000 combined diary/point rows and 2,000,000 visible name characters.

## Host checks

`StatsReport22Test` uses synthetic data only. It covers a leap February with saved and legacy time zones, a March boundary in the saved zone, active and trashed workouts, warm-ups, invalid typed rows, a compound set, time/distance separation, day and period totals, privacy defaults and opt-in, text escaping with a very long unbroken name, redaction of free-form notes/IDs/meal labels, sparse/partial values, empty history, and locale.

## Android 16 / manual acceptance

1. In a disposable profile, log completed workouts on calendar boundaries with one active and one trashed control. Verify reports agree with the completed diary for all four period types and the correct local dates. Repeat in English and Russian.
2. Start a new report. Verify all private switches are off; changing a filter changes what the preview displays. Enable one private category at a time. Reopen the screen and verify the initial settings are private again.
3. With system font enlarged, preview and save a long synthetic title, including a single unbroken word and `< > & "`. Scroll through the entire preview; open the HTML from an on-device folder while offline. Check wrapping, totals, missing markers and legends.
4. Cancel the system file picker once and verify there is no file or share activity; repeat and deliberately save to an on-device folder. No data should leave the app by network request. Compare the saved bytes with the previous visible preview, and verify both provide the same redacted values. This manual check is separate from host tests.
