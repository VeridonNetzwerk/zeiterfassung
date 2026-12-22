"""Generates the country data used by the app, the server and the web interface.

    pip install holidays babel
    python tools/make-countries.py

Writes shared/src/main/resources/countries.json (currency, first day of the week, weekly
rest days, regions) and shared/src/main/resources/holidays/<CC>.json (public holidays per
year). Sources: the `holidays` package (MIT) and the Unicode CLDR data in Babel (BSD).
Run it once a year to extend the range.
"""
import datetime as dt
import json
import warnings
from pathlib import Path

import holidays
from babel import Locale, UnknownLocaleError
from babel.numbers import get_territory_currencies

warnings.filterwarnings("ignore")
OUT = Path(__file__).resolve().parent.parent / "shared/src/main/resources"
FIRST = dt.date.today().year - 1
YEARS = range(FIRST, FIRST + 11)


# Statutory minimum break for adults: [more than this many hours, minutes].
# Only countries whose law or government page was checked. Please add a source for new ones.
BREAKS = {
    "DE": {"rules": [[6, 30], [9, 45]], "source": "https://www.gesetze-im-internet.de/arbzg/__4.html"},
    "GB": {"rules": [[6, 20]], "source": "https://www.gov.uk/rest-breaks-work"},
    "ES": {"rules": [[6, 15]], "source": "https://www.boe.es/buscar/act.php?id=BOE-A-2015-11430"},
}


def week_data(cc):
    """(first day, weekend days), 1 = Monday … 7 = Sunday; Monday and Sat/Sun if unknown."""
    try:
        loc = Locale.parse("und_" + cc)
    except (ValueError, UnknownLocaleError):
        return 1, [6, 7]
    first, start, end = loc.first_week_day, loc.weekend_start, loc.weekend_end
    days, d = [start], start
    while d != end:
        d = (d + 1) % 7
        days.append(d)
    return first + 1, [d + 1 for d in days]


def main():
    supported = holidays.list_supported_countries(include_aliases=False)
    countries = {}
    (OUT / "holidays").mkdir(parents=True, exist_ok=True)
    for old in (OUT / "holidays").glob("*.json"):
        old.unlink()
    for cc in sorted(supported):
        cls = holidays.country_holidays(cc, years=[])
        currencies = get_territory_currencies(cc)
        if not currencies:
            print("skipped (no currency):", cc)
            continue
        currency = currencies[0]
        first, weekend = week_data(cc)
        names = {}
        for alias, code in getattr(cls, "subdivisions_aliases", {}).items():
            names.setdefault(code, alias)
        subs = list(supported[cc])
        langs = getattr(cls, "supported_languages", ()) or ()
        native = getattr(cls, "default_language", None)
        english = "en_US" if "en_US" in langs else next((l for l in langs if l.startswith("en")), None)

        def days(subdiv, lang):
            try:
                h = holidays.country_holidays(cc, subdiv=subdiv, years=YEARS, language=lang)
            except NotImplementedError:
                return {}
            return {d.isoformat(): n for d, n in h.items()}

        base = days(None, native)
        base_en = days(None, english) if english else {}
        rows = {d: [n, base_en.get(d, n), None] for d, n in base.items()}
        for s in subs:
            own = days(s, native)
            own_en = days(s, english) if english else {}
            for d, n in own.items():
                if d in base:
                    continue
                row = rows.setdefault(d, [n, own_en.get(d, n), []])
                row[2].append(s)
            # Holidays that apply everywhere except here.
            for d in base:
                if d not in own:
                    row = rows[d]
                    if row[2] is None:
                        row[2] = [x for x in subs]
                    row[2] = [x for x in row[2] if x != s]
        # Compact: names once, days refer to them by index.
        table, index, out = [], {}, []
        for d in sorted(rows):
            n, e, r = rows[d]
            key = (n, e)
            if key not in index:
                index[key] = len(table)
                table.append([n] if n == e else [n, e])
            out.append([d, index[key]] if r is None else [d, index[key], r])
        (OUT / "holidays" / f"{cc}.json").write_text(
            json.dumps({"names": table, "days": out}, ensure_ascii=False, separators=(",", ":")) + "\n",
            encoding="utf-8", newline="\n")
        countries[cc] = {"currency": currency, "firstDay": first, "weekend": weekend,
                         "regions": {s: names.get(s, s) for s in subs}}
        if cc in BREAKS:
            countries[cc]["breaks"] = BREAKS[cc]
    lines = ",\n".join(f'"{c}":' + json.dumps(v, ensure_ascii=False, separators=(",", ":")) for c, v in countries.items())
    (OUT / "countries.json").write_text("{\n" + lines + "\n}\n", encoding="utf-8", newline="\n")
    print(len(countries), "countries,", YEARS[0], "to", YEARS[-1])


if __name__ == "__main__":
    main()
