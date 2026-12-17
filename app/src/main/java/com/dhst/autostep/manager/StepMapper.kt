package com.dhst.autostep.manager

import com.dhst.autostep.model.DraftStepInfo
import com.dhst.autostep.model.StepData
import com.dhst.autostep.model.StepModel

internal fun StepData.toEditor(number: Int = stepNo) = StepModel(
    stepNo = number, text = description, images = photos.toMutableList(),
    duration = duration, isBigStep = isBigStep
)

internal fun DraftStepInfo.toEditor(number: Int) = StepModel(
    stepNo = number, text = stepName, images = images.orEmpty().toMutableList(),
    duration = stepTime * 1000L, isBigStep = isUnion == 1
)
