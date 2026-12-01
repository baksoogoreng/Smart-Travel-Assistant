"""Nomor darurat per negara (ditampilkan di layar SOS). Default 112 (standar GSM: berfungsi di sebagian besar HP).

Sumber: daftar nomor darurat resmi tiap negara. Tambahkan negara lain di sini kalau perlu.
"""

# kode ISO-3166 alpha-2 -> (polisi, ambulans, pemadam)
_NUMBERS: dict[str, tuple[str, str, str]] = {
    "ID": ("110", "118", "113"),
    "JP": ("110", "119", "119"),
    "KR": ("112", "119", "119"),
    "CN": ("110", "120", "119"),
    "TW": ("110", "119", "119"),
    "HK": ("999", "999", "999"),
    "MO": ("999", "999", "999"),
    "SG": ("999", "995", "995"),
    "MY": ("999", "999", "994"),
    "TH": ("191", "1669", "199"),
    "VN": ("113", "115", "114"),
    "PH": ("911", "911", "911"),
    "KH": ("117", "119", "118"),
    "LA": ("191", "195", "190"),
    "MM": ("199", "192", "191"),
    "BN": ("993", "991", "995"),
    "TL": ("112", "110", "115"),
    "IN": ("112", "108", "101"),
    "LK": ("119", "1990", "110"),
    "NP": ("100", "102", "101"),
    "AU": ("000", "000", "000"),
    "NZ": ("111", "111", "111"),
    "US": ("911", "911", "911"),
    "CA": ("911", "911", "911"),
    "MX": ("911", "911", "911"),
    "GB": ("999", "999", "999"),
    "IE": ("112", "112", "112"),
    "SA": ("999", "997", "998"),
    "AE": ("999", "998", "997"),
    "QA": ("999", "999", "999"),
    "TR": ("112", "112", "112"),
    "EG": ("122", "123", "180"),
}

# Negara Uni Eropa & sekitarnya memakai 112 untuk semua layanan
_EU_112 = {
    "AT", "BE", "BG", "HR", "CY", "CZ", "DK", "EE", "FI", "FR", "DE", "GR", "HU", "IT", "LV", "LT", "LU",
    "MT", "NL", "PL", "PT", "RO", "SK", "SI", "ES", "SE", "NO", "IS", "CH", "LI",
}


def emergency_numbers(country_code: str | None) -> dict:
    cc = (country_code or "").upper()
    if cc in _NUMBERS:
        police, ambulance, fire = _NUMBERS[cc]
    else:
        police = ambulance = fire = "112"
    return {
        "countryCode": cc or None,
        "police": police,
        "ambulance": ambulance,
        "fire": fire,
        "general": "112",
        "known": cc in _NUMBERS or cc in _EU_112,
    }
