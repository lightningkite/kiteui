package com.lightningkite.kiteui.views.l2


@JsModule("turndown")
@JsNonModule
@JsName("default")
public external class TurndownService(options: TurndownOptions = definedExternally) {
    public val options: TurndownOptions
    public val rules: dynamic

    public fun turndown(html: String): String
    public fun keep(filter: Array<String>): Unit
    public fun addRule(key: String, rule: dynamic): Unit
}


public external interface TurndownOptions {
    public var rules: dynamic?
    public var headingStyle: String?
    public var hr: String?
    public var bulletListMarker: String?
    public var codeBlockStyle: String?
    public var fence: String?
    public var emDelimiter: String?
    public var strongDelimiter: String?
    public var linkStyle: String?
    public var linkReferenceStyle: String?
    public var br: String?
    public var preformattedCode: Boolean?
    public var blankReplacement: ((content: String, node: dynamic) -> String)?
    public var keepReplacement: ((content: String, node: dynamic) -> String)?
    public var defaultReplacement: ((content: String, node: dynamic) -> String)?
}
