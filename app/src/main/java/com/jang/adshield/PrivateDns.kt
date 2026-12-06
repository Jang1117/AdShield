package com.jang.adshield

import android.content.Context
import android.provider.Settings

/**
 * Android '비공개 DNS'가 특정 호스트 이름으로 고정(엄격 모드)되면 시스템이 VPN이 알려 준 DNS 대신
 * 그 서버로 직접 암호화 조회를 보내므로 AdShield를 거치지 않는다.
 */
object PrivateDns {
    data class Status(val mode: String, val host: String?) { val strict get() = mode == "hostname" }

    fun read(context: Context): Status {
        val resolver = context.contentResolver
        val mode = try { Settings.Global.getString(resolver, "private_dns_mode") } catch (_: Exception) { null }
        val host = try { Settings.Global.getString(resolver, "private_dns_specifier") } catch (_: Exception) { null }
        return Status(mode ?: "off", host?.takeIf { it.isNotBlank() })
    }

    /** 사용자에게 보여 줄 경고. 문제가 없으면 null. */
    fun warning(status: Status): String? =
        if (!status.strict) null
        else "비공개 DNS가 ${status.host ?: "지정한 서버"}로 고정되어 있어 AdShield를 거치지 않고 광고가 차단되지 않을 수 있습니다. " +
            "설정 → 네트워크 → 비공개 DNS를 ‘자동’ 또는 ‘끔’으로 바꿔 주세요. (눌러서 네트워크 설정 열기)"
}
