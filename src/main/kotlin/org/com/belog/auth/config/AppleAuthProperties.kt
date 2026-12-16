package org.com.belog.auth.config

import jakarta.validation.constraints.NotBlank
import org.com.belog.auth.domain.AppleLoginPlatform
import org.springframework.boot.context.properties.ConfigurationProperties
import org.springframework.validation.annotation.Validated
import java.net.URI

@Validated
@ConfigurationProperties("auth.apple")
class AppleAuthProperties(
    @field:NotBlank
    val iosClientId: String,
    @field:NotBlank
    val webClientId: String,
    val webRedirectUri: URI,
    @field:NotBlank
    val teamId: String,
    @field:NotBlank
    val keyId: String,
    @field:NotBlank
    val privateKeyBase64: String,
) {
    init {
        require(iosClientId != webClientId) { "Apple iOS Bundle ID and web Services ID must be distinct." }
        require(
            webRedirectUri.scheme == "https" &&
                !webRedirectUri.host.isNullOrBlank() &&
                webRedirectUri.rawFragment == null &&
                webRedirectUri.rawUserInfo == null,
        ) { "Apple web redirect URI must be an HTTPS URL without a fragment or user information." }
    }

    fun clientId(platform: AppleLoginPlatform): String =
        when (platform) {
            AppleLoginPlatform.IOS -> iosClientId
            AppleLoginPlatform.WEB -> webClientId
        }
}
