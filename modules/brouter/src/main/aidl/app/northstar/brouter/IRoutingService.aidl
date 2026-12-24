package app.northstar.brouter;

// Heavy, call in a background thread. Both return null when fine, else an error text.
interface IRoutingService {
    // Writes BRouter's GeoJSON answer to the file [answerFile] (a long route is too large for a binder call); headingDeg < 0 = unknown
    String route(double fromLat, double fromLon, double toLat, double toLon, String profile, int headingDeg, String answerFile);
    // Checks all checksums of a downloaded routing file
    String check(String file);
}
