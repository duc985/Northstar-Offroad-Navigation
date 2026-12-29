# Known limitations

These apply to version {{ version }}.

- The group ride over LoRa has not been tested on a real ride yet.
- US public lands and the USGS 3DEP elevation data have been tested in the emulator only, not yet on a ride.
- UK byways have been tested in the emulator only, not yet on a ride.
- The arrival estimated from your own pace has been tested on simulated rides only.
- The distance under “Fuel nearby” is a straight line; the road there is usually longer.
- The search finds workshops only if they sell motorcycles or cars; the maps don't contain the others.
- Elevation values from GPS can be missing for the first moments after the start: Northstar holds back implausible ones.

Northstar crashed? See [](crash-reports.md). Found something odd? Please open an [issue on GitHub](https://github.com/duc985/northstar-releases/issues/new?template=bug_report.yml). GPX tracks and ride logs contain your positions, so do not attach them to a public issue.
