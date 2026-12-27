# Al-Habib prayer times

Every hour this looks for a new timetable image on https://alhabib.co.uk/timetable/, reads it, checks it and updates `times.json`. The iPhone widget reads that file.

A sheet is only published if every time was read the same way twice, and the dates, weekdays, order of the prayers and day-to-day changes all make sense. If not, nothing is changed, the run fails and GitHub emails the owner of the repository.

Unofficial. The masjid's own timetable always comes first.
