package de.yodoki.xlauthenticator.core

/** Why user input was rejected. The UI turns these into localized messages. */
sealed interface InputError {
    data object EmptySecret : InputError
    data class InvalidSecretChar(val char: Char) : InputError
    data object InvalidUri : InputError
    data object NotTotp : InputError
    data object MissingSecret : InputError
    data object UnsupportedDigits : InputError
    data object UnsupportedPeriod : InputError
    data object UnsupportedAlgorithm : InputError
    data object EmptyHost : InputError
    data object MissingBracket : InputError
    data object InvalidPort : InputError
    data object InvalidIpv6 : InputError
    data object InvalidIpv4 : InputError
    data object InvalidHostname : InputError
}

class InputException(val error: InputError) : IllegalArgumentException(error.toString())

internal fun requireInput(condition: Boolean, error: () -> InputError) {
    if (!condition) throw InputException(error())
}
