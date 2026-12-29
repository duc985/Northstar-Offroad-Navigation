# Installing and updating

Northstar is not in the Google Play Store and does not need it. Download the APK from [GitHub](https://github.com/duc985/northstar-releases), or use the free app **Obtainium**, which installs Northstar and tells you about updates:

1. Install Obtainium.
2. In Obtainium tap “Add app” and paste `https://github.com/duc985/northstar-releases`.
3. Tap “Install”. Obtainium checks for new versions from then on.

Updates install over the old version; your maps, tracks and settings are kept.

(coming-from-0-7-3)=
## Coming from version 0.7.3 or older

Newer versions have a new app ID and their own signing key. Android therefore installs them as a second app next to the old Northstar instead of updating it. You only have to do this once. Keep the old app until everything has arrived in the new one:

1. **Save the settings.** In the old app tap **Settings › System › Save settings**. Do not pass the file on: it contains your key for online routing and the members of your LoRa group.
2. **Save tracks, POIs and recordings.** What is in your sync folder is safe. If you don't use one, choose a **Sync folder** on the GPX page of the old app now:
   - Your recordings are copied to `northstar/recordings` in it. You can also share or save each one under **Settings › Functions › Ride recording**.
   - “My POIs” is written to the folder as soon as you add a POI with **+ POI**; one is enough, the file then holds all of them.
   - Tracks and POI files you imported by hand can't be exported from the old app. Have the original GPX files ready.
3. **Install the new version.** With Obtainium, first remove the old entry, because it refuses an app with a new ID: remove Northstar in Obtainium and choose only “Remove from Obtainium”, not “Uninstall from device”. Then add it again as described above.
4. **Load the settings.** In the new app tap **Settings › System › Load settings**. Allow the permissions again, also “Display over other apps” if you use “Start with the device”.
5. **Bring back the tracks.** On the GPX page tap the round button with the two arrows and choose the same sync folder. Then import the other GPX files with **+ Track**. Recordings are not read back from the folder: import the ones you want to follow. Colors and hidden tracks have to be set again.
6. **Download the maps again** under **Settings › Map**, best with Wi-Fi. The routing files for offline routing come with them. Elevation data, overlays (UK byways, US public lands) and map themes you imported are needed again too.
7. **Check everything, then uninstall the old Northstar.** This deletes its maps, tracks and recordings. Until then use only one of the two apps at a time, and switch off “Start with the device” in the old one.

### The BRouter app

Offline routing is now built into Northstar. If you installed the separate BRouter app only for Northstar, you can uninstall it. Keep it if another app uses it, for example OsmAnd or Locus Map. Its routing files can't be taken over; Northstar downloads its own with the maps.
