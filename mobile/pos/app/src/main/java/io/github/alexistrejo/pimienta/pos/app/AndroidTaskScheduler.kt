package io.github.alexistrejo.pimienta.pos.app

import android.content.Context
import io.github.alexistrejo.pimienta.pos.data.printing.PrintWorker
import io.github.alexistrejo.pimienta.pos.data.sync.SyncWorker
import io.github.alexistrejo.pimienta.pos.data.sync.TaskScheduler

// Android WorkManager implementation of TaskScheduler.
class AndroidTaskScheduler(context: Context) : TaskScheduler {
    private val app = context.applicationContext

    override fun enqueueSync() = SyncWorker.enqueue(app)

    override fun cancelSync() = SyncWorker.cancel(app)

    override fun enqueuePrint() = PrintWorker.enqueue(app)

    override fun enqueuePrintAfterLink() = PrintWorker.enqueueAfterLink(app)

    override fun cancelPrint() = PrintWorker.cancel(app)
}
