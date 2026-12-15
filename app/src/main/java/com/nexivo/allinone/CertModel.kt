package com.nexivo.allinone

/** One certificate type. Placeholders: {name} {achievement} {event} {org} {course} {duration} {location} {cls} {date}.
 *  Text in [ ] is shown only if every placeholder inside it is filled. {key|fallback} uses the fallback when empty. */
class CKind(val label: String, val sub: String, val lead: String, val body: String)

object CKinds {
    private const val P = "This certificate is proudly presented to"
    private const val A = "This certificate is awarded to"
    val all = listOf(
        CKind("Achievement", "OF ACHIEVEMENT", P, "in recognition of outstanding achievement[ as {achievement}][ in {event}][ at {org}][ on {date}]."),
        CKind("Participation", "OF PARTICIPATION", A, "for active participation in {event|the event}[ organised by {org}][ held at {location}][ on {date}]."),
        CKind("Academic Excellence", "OF ACADEMIC EXCELLENCE", P, "for outstanding academic performance[ in {cls}][ securing {achievement}][ at {org}][ during {duration}]."),
        CKind("First Position", "FIRST POSITION", P, "for securing First Position in {event|the competition}[ organised by {org}][ on {date}]."),
        CKind("Second Position", "SECOND POSITION", P, "for securing Second Position in {event|the competition}[ organised by {org}][ on {date}]."),
        CKind("Third Position", "THIRD POSITION", P, "for securing Third Position in {event|the competition}[ organised by {org}][ on {date}]."),
        CKind("Competition Winner", "OF VICTORY", P, "for winning {event|the competition}[ with {achievement}][ organised by {org}][ on {date}]."),
        CKind("Sports Achievement", "OF SPORTS ACHIEVEMENT", P, "for exceptional performance in {event|the sports event}[ achieving {achievement}][ at {org}][ on {date}]."),
        CKind("Science Exhibition", "OF PARTICIPATION", A, "for presenting an innovative project[ titled {achievement}] at {event|the Science Exhibition}[ organised by {org}][ on {date}]."),
        CKind("Course Completion", "OF COMPLETION", P, "for successfully completing the course {course|____}[ over {duration}][ at {org}][ on {date}]."),
        CKind("Workshop", "OF PARTICIPATION", A, "for attending the workshop {event|____}[ held at {location}][ organised by {org}][ on {date}]."),
        CKind("Training", "OF TRAINING", P, "for successfully completing training in {course|____}[ for {duration}][ at {org}][ on {date}]."),
        CKind("Internship", "OF INTERNSHIP", P, "for completing an internship[ in {course}][ for {duration}][ at {org}][ ending {date}]."),
        CKind("Appreciation", "OF APPRECIATION", P, "in sincere appreciation of valuable contribution[ to {event}][ at {org}][ on {date}]."),
        CKind("Volunteer", "OF VOLUNTEERING", P, "for dedicated voluntary service[ at {event}][ with {org}][ on {date}]."),
        CKind("Leadership", "OF LEADERSHIP", P, "for showing excellent leadership[ as {achievement}][ at {org}][ during {duration}]."),
        CKind("Attendance", "OF PERFECT ATTENDANCE", P, "for excellent attendance[ in {cls}][ during {duration}][ at {org}]."),
        CKind("Merit", "OF MERIT", P, "for outstanding merit[ in {event}][ securing {achievement}][ at {org}][ on {date}]."),
        CKind("Best Performer", "BEST PERFORMER", P, "for being the best performer[ in {event}][ at {org}][ on {date}]."),
        CKind("Teacher Appreciation", "OF APPRECIATION", P, "in heartfelt gratitude for dedicated teaching and guidance[ at {org}][ on {date}]."),
        CKind("Project Completion", "OF COMPLETION", P, "for successfully completing the project[ {achievement}][ at {org}][ on {date}]."),
        CKind("Special Recognition", "OF SPECIAL RECOGNITION", P, "in special recognition of exceptional effort[ in {event}][ at {org}][ on {date}]."),
        CKind("Excellence", "OF EXCELLENCE", P, "for demonstrating excellence[ in {achievement}][ at {org}][ on {date}].")
    )
}

/** Colours are ARGB. frame: 0 double, 1 corners, 2 bands, 3 thin, 4 royal. deco: 1 = soft corner circles. */
class CStyle(val label: String, val bg: Int, val primary: Int, val accent: Int, val text: Int, val muted: Int, val frame: Int, val deco: Int = 0)

object CStyles {
    val all = listOf(
        CStyle("Classic", 0xFFFDF8EC.toInt(), 0xFF1F2A55.toInt(), 0xFFB8892B.toInt(), 0xFF2B2B2B.toInt(), 0xFF6B6B6B.toInt(), 0),
        CStyle("Royal Gold", 0xFF14213D.toInt(), 0xFFE8C468.toInt(), 0xFFF4DC9B.toInt(), 0xFFF5F0E1.toInt(), 0xFFC9B98A.toInt(), 4),
        CStyle("Modern", 0xFFFFFFFF.toInt(), 0xFF0F766E.toInt(), 0xFFF25F4C.toInt(), 0xFF222222.toInt(), 0xFF666666.toInt(), 2),
        CStyle("Minimal", 0xFFFFFFFF.toInt(), 0xFF111111.toInt(), 0xFF888888.toInt(), 0xFF222222.toInt(), 0xFF777777.toInt(), 3),
        CStyle("Academic", 0xFFFBF6EA.toInt(), 0xFF7A1F2B.toInt(), 0xFFC99A2E.toInt(), 0xFF2A2A2A.toInt(), 0xFF6A6A6A.toInt(), 0),
        CStyle("Colourful", 0xFFFFFFFF.toInt(), 0xFF5B3FD1.toInt(), 0xFFFF8A00.toInt(), 0xFF262626.toInt(), 0xFF6E6E6E.toInt(), 1, 1),
        CStyle("Elegant", 0xFFFFF8F3.toInt(), 0xFF8C4A3E.toInt(), 0xFFB76E79.toInt(), 0xFF3A2E2B.toInt(), 0xFF8A7A75.toInt(), 1),
        CStyle("Corporate", 0xFFFFFFFF.toInt(), 0xFF1D4ED8.toInt(), 0xFF0EA5E9.toInt(), 0xFF1F2937.toInt(), 0xFF6B7280.toInt(), 2)
    )
}

data class Cert(
    val kind: Int = 0, val style: Int = 0, val size: String = "A4", val landscape: Boolean = true,
    val title: String = "", val name: String = "", val achievement: String = "", val event: String = "", val org: String = "",
    val course: String = "", val duration: String = "", val location: String = "", val cls: String = "", val date: String = "",
    val certId: String = "", val body: String = "", val s1Name: String = "", val s1Role: String = "", val s2Name: String = "",
    val s2Role: String = "", val seal: Boolean = true, val extra: String = "", val qr: Boolean = false
) {
    fun toMap(): Map<String, String> = mapOf("kind" to "$kind", "style" to "$style", "size" to size, "land" to "$landscape", "title" to title,
        "name" to name, "ach" to achievement, "event" to event, "org" to org, "course" to course, "dur" to duration, "loc" to location,
        "cls" to cls, "date" to date, "id" to certId, "body" to body, "s1n" to s1Name, "s1r" to s1Role, "s2n" to s2Name, "s2r" to s2Role, "seal" to "$seal", "extra" to extra, "qr" to "$qr")

    companion object {
        fun fromMap(m: Map<String, String>) = Cert(
            kind = m["kind"]?.toIntOrNull() ?: 0, style = m["style"]?.toIntOrNull() ?: 0, size = m["size"] ?: "A4",
            landscape = m["land"] != "false", title = m["title"] ?: "", name = m["name"] ?: "", achievement = m["ach"] ?: "",
            event = m["event"] ?: "", org = m["org"] ?: "", course = m["course"] ?: "", duration = m["dur"] ?: "", location = m["loc"] ?: "",
            cls = m["cls"] ?: "", date = m["date"] ?: "", certId = m["id"] ?: "", body = m["body"] ?: "", s1Name = m["s1n"] ?: "",
            s1Role = m["s1r"] ?: "", s2Name = m["s2n"] ?: "", s2Role = m["s2r"] ?: "", seal = m["seal"] != "false", extra = m["extra"] ?: "", qr = m["qr"] == "true"
        )
    }
}
