package org.cloudea.wirelesslogistics.util

import org.apache.logging.log4j.LogManager
import org.apache.logging.log4j.Logger
import org.cloudea.wirelesslogistics.WirelessLogistics

internal val logger: Logger = LogManager.getLogger(WirelessLogistics.MOD_ID)

internal inline fun info(message: () -> String) = logger.info(message())
internal inline fun warn(message: () -> String) = logger.warn(message())
internal inline fun debug(message: () -> String) {
    if (logger.isDebugEnabled) logger.debug(message())
}
