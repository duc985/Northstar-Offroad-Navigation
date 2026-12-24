# Crash reports

If Northstar crashes, it writes a report and keeps it on your device. **Nothing is sent by itself**: we only learn about a crash if you share the report.

After the next start, the map shows “Northstar crashed last time” for a minute. Tap **Report** to read it, or ✕ to hide the message. Later you find it under **Settings › System › Crash report**; this row is only there after a crash.

- **Share:** passes the report on as text, for example by email or messenger.
- **Copy:** puts the text on the clipboard, for example for the [bug report form](https://github.com/duc985/northstar-releases/issues/new?template=bug_report.yml).
- **Delete:** removes all stored reports. Northstar keeps the last three.

## What is in it

- version of Northstar, model of the device and Android version
- time of the crash, how long Northstar had been running and how much memory it used
- which functions (modules) were switched on
- the kind of error and the place in the program where it happened

Your position, tracks, POIs, destinations, file names and keys are not in it. Error messages that could contain such things are left out; the report then says “message left out”. You can therefore post it in a public issue. If you can, add what you did just before the crash.

A report is only written when the program itself fails. If the screen freezes, or Android closes Northstar because memory runs out, there is none.
