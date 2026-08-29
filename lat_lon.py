import time
from geopy.geocoders import Nominatim
from geopy.exc import GeocoderServiceError

DEFAULT_COORDS = {
    "tirupati": (13.6288, 79.4192),
    "piler": (13.6578, 79.2933),
    "default": (13.6288, 79.4192),
}


def get_lat_lon(place_name):
    name = (place_name or "").strip().lower()
    if not name:
        return DEFAULT_COORDS["default"]
    if name in DEFAULT_COORDS:
        return DEFAULT_COORDS[name]

    try:
        geolocator = Nominatim(user_agent="ev_range_predictor", timeout=3)
        location = geolocator.geocode(place_name, exactly_one=True)
        if location:
            return (float(location.latitude), float(location.longitude))
    except Exception as e:
        print(f"⚠ Geocoding error: {e}")

    return DEFAULT_COORDS["default"]


def main():
    location_start = "Tirupati"
    location_end = "Piler"
    lat_start, lon_start = get_lat_lon(location_start)
    time.sleep(1)
    lat_end, lon_end = get_lat_lon(location_end)
    return lat_start, lon_start, lat_end, lon_end