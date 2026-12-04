// DeviceForm.kt

package com.mochyy.mochymusic.connect

// the shape of a device for its icon, apart from kind (pc or phone) which is what the wire protocol routes on
enum class DeviceForm(val wire: String) {
    Desktop("desktop"),
    Laptop("laptop"),
    Phone("phone"),
    Tablet("tablet"),
    Tv("tv"),
    ;

    companion object {
        private val LaptopWords = listOf("laptop", "notebook", "macbook", "thinkpad")

        // what a device said it is; null for a missing or unknown value
        fun parse(raw: String?): DeviceForm? = entries.firstOrNull { it.wire == raw }

        // the form a device sent, or when it sent none a guess from its kind and the name it gave
        fun resolve(declared: String?, kind: String, name: String): DeviceForm {
            parse(declared)?.let { return it }
            if (kind == "phone") return Phone
            val lower = name.lowercase()
            return if (LaptopWords.any { it in lower }) Laptop else Desktop
        }
    }
}
