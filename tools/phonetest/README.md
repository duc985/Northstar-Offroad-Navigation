# Northstar Phone Test

A small app of its own, not part of Northstar: do the notifications of an iPhone reach an Android tablet over Bluetooth, does the
connection come back by itself, and does it disturb remote, OBD2 and camera? It writes a report to send back. No app on the iPhone
is needed apart from one fallback for pairing, no internet permission. Android 12 and newer.

- Protocol, session and banner rules: `core/src/main/kotlin/app/northstar/core/phone/` (plain Kotlin, tests in `PhoneTest`).
- Bluetooth, screen and report: here. "Demo message" and "Demo call" run through the same code without an iPhone.
- Build: `gradlew.bat :phonetest:assembleFieldtest` (signed with the debug key of the PC that builds it).

## How it works

The iPhone offers the Apple Notification Center Service (ANCS) to every device that is paired with it and allowed to read. The
iPhone is always the GATT server, no matter who connected to whom.

1. Pair, in one of three ways (below).
2. Search the services. ANCS can come and go: search again when the iPhone reports a change, else every 15 s.
3. Subscribe to Data Source, then to Notification Source. Events begin at once.
4. For each new event ask for app, title, subtitle and text through the Control Point, one question at a time. Calls go first.
   Notifications that were there before are not shown, except a call that is still ringing.
5. Nothing heard after 20 s: subscribe anew, up to 6 times. Reported reason: whoever subscribed before the iPhone's user tapped
   "Allow" hears nothing.
6. Connection lost: two quick tries, then wait for the iPhone (`autoConnect`) and advertise at the same time, so that it can come
   by itself.

## Three ways to pair, because it is not known which one works

1. The tablet finds the iPhone over classic Bluetooth and pairs; the keys for Bluetooth LE come along, if both sides support that.
2. The tablet advertises that it looks for ANCS (service solicitation) and the iPhone connects from Settings > Bluetooth. WearBridge
   reports that iOS 26 does not list such devices; connecting once with an app such as nRF Connect is their way around it.
3. Like 2, with the service number of a keyboard added. One report says that the device was listed after this and a change of address.

## Sources

- Apple, ANCS specification: https://developer.apple.com/library/archive/documentation/CoreBluetooth/Reference/AppleNotificationCenterServiceSpecification/Specification/Specification.html
  (values: appendix of the same document). The figures with the byte order were not readable; little endian was an assumption
  until the first real iPhone confirmed it.
- README of WearBridge (ANCS on Wear OS, MIT; no code taken): https://github.com/k97/WearBridge
- "The Bluetooth Accessory iOS Would Not Show" (one author, one device): https://dev.to/harrisonsec/the-bluetooth-accessory-ios-would-not-show-512e

## Not known yet

Tried with one iPhone and a Nor7 (Android 16), 2027-01-01, the iPhone already paired (first way): connected within a second, message and
app name after about 0.1 s, a call, back by itself after Bluetooth was switched off and on. Not tried: the other two ways, coming back into
reach after a while, other Bluetooth devices at the same time. Also checked: the logic against a simulated iPhone, and the Bluetooth part against a simulated
radio (connect, pair, loss and return, Bluetooth off and on, no permission on the iPhone).

Messages that arrive while the connection is gone are not shown later: after the return iOS reports them as old.
