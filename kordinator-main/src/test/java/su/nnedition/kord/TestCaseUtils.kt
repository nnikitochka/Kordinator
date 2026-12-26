package su.nnedition.kord

import su.nnedition.kord.service.media.MediaScannerService

/** Запускает сканирование и ожидает его завершения в интеграционных тестах. */
class TestCaseUtils private constructor() {
    companion object {
        @JvmStatic
        fun waitForScanFinish(mediaScannerService: MediaScannerService) {
            while (mediaScannerService.isScanning) {
                try {
                    Thread.sleep(100)
                } catch (interrupted: InterruptedException) {
                    interrupted.printStackTrace()
                }
            }
        }

        @JvmStatic
        fun execScan(mediaScannerService: MediaScannerService) {
            mediaScannerService.scanLibrary()
            waitForScanFinish(mediaScannerService)
        }
    }
}
