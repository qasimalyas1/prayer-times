# Prayer times

Timetables for two masjids, read by iPhone widgets:

| Masjid | Source | Times |
|---|---|---|
| Al-Habib | https://alhabib.co.uk/timetable/ | `times.json` |
| Masjid al-Ummah, Smethwick | https://abrahamicfoundation.org.uk/services/masjid-al-ummah-sandwell/ | `ummah/times.json` |

Every hour, and about every 15 minutes from the 28th to the 1st, this looks for new timetables, reads them, checks them and updates the times. Al-Habib's timetable is an image. Masjid al-Ummah's is a PDF, found through the Timetable link on its page.

A timetable is only published if the dates, weekdays, order of the prayers and day-to-day changes all make sense, and text in images was read the same way twice. If not, its times are not changed, the run fails and GitHub emails the owner of the repository.

`abrahamic/` holds older times for The Cube, Birmingham, and is no longer updated.

Unofficial. Each masjid's own timetable always comes first.
