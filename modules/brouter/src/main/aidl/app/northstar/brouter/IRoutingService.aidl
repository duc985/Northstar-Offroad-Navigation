package app.northstar.brouter;

// Heavy, call in a background thread. route and check return null when fine, else an error text.
interface IRoutingService {
    // Writes BRouter's GeoJSON answer to the file [answerFile] (a long route is too large for a binder call); headingDeg < 0 = unknown; nogos: closed places "lon,lat,radius|…", empty = none; alternative: 0 = the best route, 1 = the next one on other roads
    String route(double fromLat, double fromLon, double toLat, double toLon, String profile, int headingDeg, String nogos, int alternative, String answerFile);
    // Checks all checksums of a downloaded routing file
    String check(String file);
    // Ends the running route() soon; it then returns an error
    oneway void cancel();
}
