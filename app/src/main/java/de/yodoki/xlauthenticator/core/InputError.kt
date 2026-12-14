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
    /** A transfer QR code or backup that cannot be read. */
    data object InvalidTransfer : InputError
    /** A transfer QR code or backup from a newer app version. */
    data object TransferTooNew : InputError
    /** The chosen file is not an XL Authenticator backup. */
    data object NotABackup : InputError
    /** The backup password is wrong (or the file was changed). */
    data object WrongPassword : InputError
}

class InputException(val error: InputError) : IllegalArgumentException(error.toString())

internal fun requireInput(condition: Boolean, error: () -> InputError) {
    if (!condition) throw InputException(error())
}
