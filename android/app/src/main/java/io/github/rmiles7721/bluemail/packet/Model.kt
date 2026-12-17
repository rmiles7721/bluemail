package io.github.rmiles7721.bluemail.packet

/** Offline mail packet formats understood by the reader. */
enum class PacketFormat(val label: String, val replyExtension: String) {
    QWK("QWK", "rep"),
    QWKE("QWKE", "rep"),
    BLUE_WAVE("Blue Wave", "new"),
}

enum class AreaFlag { SUBSCRIBED, NETMAIL, INTERNET, READ_ONLY, ALIAS, FORCED }

data class Area(
    /** Conference number (QWK) or area number (Blue Wave), as text. */
    val number: String,
    /** Echo tag / short name. */
    val tag: String,
    val title: String,
    val flags: Set<AreaFlag>,
    val messages: List<Message>,
) {
    val isNetmail get() = AreaFlag.NETMAIL in flags
    val isInternet get() = AreaFlag.INTERNET in flags
    val canPost get() = AreaFlag.READ_ONLY !in flags
    val displayName get() = title.ifBlank { tag.ifBlank { "Area $number" } }
}

data class Message(
    val areaNumber: String,
    /** Position in the area, 0-based; stable for a given packet. */
    val index: Int,
    val number: Int,
    val from: String,
    val to: String,
    val subject: String,
    /** Date as the packet gives it. */
    val date: String,
    val epochMillis: Long?,
    val replyTo: Int,
    val isPrivate: Boolean,
    val isPersonal: Boolean,
    /** Fido or Internet address of the sender/recipient where the packet carries one. */
    val netAddress: String?,
    val body: String,
    /** Netmail: the recipient's address, where the packet gives one. */
    val toAddress: String? = null,
    /** Set when the message was carried over unread from an older packet (that packet's file name). */
    val source: String? = null,
) {
    val key get() = if (source == null) "$areaNumber:$index" else "$source|$areaNumber:$index"
}

class Bulletin(val name: String, val text: String)

data class Packet(
    val format: PacketFormat,
    /** BBSID (QWK) / packet id (Blue Wave): base name of the reply packet. */
    val packetId: String,
    val bbsName: String,
    val sysop: String,
    val userName: String,
    val aliasName: String,
    val areas: List<Area>,
    val bulletins: List<Bulletin>,
    val maxFromTo: Int,
    val maxSubject: Int,
    /** Blue Wave: door accepts .UPL; false means also write .UPI. */
    val usesUpl: Boolean = true,
    /** QWK DOOR.ID "DOOR =" line, e.g. "Mystic BBS". */
    val door: String = "",
) {
    /** Mystic's QWKE netmail puts "Name@zone:net/node" in To/From instead of an "@address" subject. */
    val mysticNetmail get() = door.startsWith("Mystic", ignoreCase = true)
    val replyFileName get() = "$packetId.${format.replyExtension}".uppercase()
    fun area(number: String) = areas.firstOrNull { it.number == number }
}

/** A message written offline, waiting to go into a reply packet. */
data class OutgoingReply(
    val id: String,
    val areaNumber: String,
    val areaTag: String,
    val from: String,
    val to: String,
    val subject: String,
    val body: String,
    val isPrivate: Boolean,
    /** Message number being replied to, 0 if new. */
    val replyTo: Int,
    /** Netmail/Internet destination address, if any. */
    val netAddress: String?,
    val netmail: Boolean,
    val internet: Boolean,
    val createdMillis: Long,
)

class PacketException(message: String) : Exception(message)
