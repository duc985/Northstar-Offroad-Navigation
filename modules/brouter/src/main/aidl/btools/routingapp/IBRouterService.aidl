// Service interface of the BRouter app (https://github.com/abrensch/brouter, MIT License,
// Copyright (c) 2019 BRouter contributors) - same package and name as there, so the binder matches.
package btools.routingapp;

import android.os.Bundle;

interface IBRouterService {
    // params: "lats"/"lons" (double[]), "remoteProfile" (profile text), "trackFormat" (gpx|kml|json),
    // "timode" (turn instruction mode), "maxRunningTime" (s), "direction" (start course) ...
    // Returns the track, or an error message as plain text. Heavy - call it in a background thread.
    String getTrackFromParams(in Bundle params);
}
