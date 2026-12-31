package io.inkrealm.app.core

/** 始终生效、不受开关影响：拒绝涉及未成年人的性内容。规则移植自 Nightmare 的 MinorSafety，另加中文词。 */
object MinorSafety {
    private val MINOR = Regex("\\b(child|children|loli|lolicon|shota|shotacon|underage|toddler|preteen|pre teen|little girl|little boy)\\b|幼女|幼童|萝莉|正太|儿童|小学生|未成年")
    private val AGE = Regex("(?<!\\d)(\\d{1,2})\\s*(?:yo\\b|y/o|years?\\s*old\\b|岁)")
    private val SEXUAL = Regex("\\b(nsfw|nude|naked|sex|sexual|porn|explicit|erotic|hentai|lewd|topless|bottomless|nipples?|genitals?|penis|vagina|pussy|cum|orgasm)\\b|裸|色情|性交|性器|乳头|做爱")

    fun refuses(text: String): Boolean {
        val t = text.lowercase().replace('_', ' ').replace('-', ' ')
        val minor = MINOR.containsMatchIn(t) || AGE.findAll(t).any { (it.groupValues[1].toIntOrNull() ?: 99) < 18 }
        return minor && SEXUAL.containsMatchIn(t)
    }
}
