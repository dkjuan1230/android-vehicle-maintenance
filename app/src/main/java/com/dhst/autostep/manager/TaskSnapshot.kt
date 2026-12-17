package com.dhst.autostep.manager

import com.dhst.autostep.model.StepData
import com.dhst.autostep.model.StepModel
import com.dhst.autostep.model.SubmitStepData
import com.dhst.autostep.model.TaskModel

/** 隔离编辑中的可变列表，保证上传、请求和本地记录使用同一份步骤。 */
internal fun List<StepModel>.snapshotSteps(): MutableList<StepData> = mapTo(mutableListOf()) {
    StepData(
        stepNo = it.stepNo,
        description = it.text,
        isBigStep = it.isBigStep,
        photos = it.images.toMutableList(),
        duration = it.duration
    )
}

internal fun TaskModel.submissionSteps(urls: Map<String, String>): List<SubmitStepData> =
    steps.mapIndexedNotNull { index, step ->
        if (index == steps.lastIndex && step.description.isBlank()) return@mapIndexedNotNull null
        SubmitStepData(
            seq = index + 1,
            stepName = step.description,
            isUnion = if (step.isBigStep) 1 else 0,
            stepTime = if (step.duration > 0) (step.duration / 1000).toInt() else 1,
            images = step.photos.mapNotNull { urls[it] }
        )
    }

internal fun TaskModel.synced(draftId: String?, now: Long = System.currentTimeMillis()) = copy(
    serverDraftId = draftId,
    isDraft = false,
    isSynced = true,
    syncTime = now,
    submitTime = submitTime ?: now
)
