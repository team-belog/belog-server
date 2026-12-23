package org.com.belog.global.error

private const val MAX_CAUSE_DEPTH = 5

fun Throwable.causeChain(): Sequence<Throwable> = generateSequence(this) { it.cause }.take(MAX_CAUSE_DEPTH)

/** 예외 메시지에는 응답 본문이나 URL이 포함될 수 있어 로그에는 예외 종류만 남긴다. */
fun Throwable.typeChain(): String = causeChain().joinToString(" > ") { it.javaClass.simpleName }
