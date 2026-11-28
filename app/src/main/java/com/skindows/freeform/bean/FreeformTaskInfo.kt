package com.skindows.freeform.bean

import android.graphics.Rect
import android.os.Parcel
import android.os.Parcelable

data class FreeformTaskInfo(
    val taskId: Int,
    val displayId: Int,
    val userId: Int,
    val packageName: String,
    val activityName: String,
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
    val windowingMode: Int,
    val isVisible: Boolean
) : Parcelable {

    val boundsRect: Rect
        get() = Rect(left, top, right, bottom)

    constructor(parcel: Parcel) : this(
        taskId = parcel.readInt(),
        displayId = parcel.readInt(),
        userId = parcel.readInt(),
        packageName = parcel.readString().orEmpty(),
        activityName = parcel.readString().orEmpty(),
        left = parcel.readInt(),
        top = parcel.readInt(),
        right = parcel.readInt(),
        bottom = parcel.readInt(),
        windowingMode = parcel.readInt(),
        isVisible = parcel.readByte().toInt() != 0
    )

    override fun writeToParcel(parcel: Parcel, flags: Int) {
        parcel.writeInt(taskId)
        parcel.writeInt(displayId)
        parcel.writeInt(userId)
        parcel.writeString(packageName)
        parcel.writeString(activityName)
        parcel.writeInt(left)
        parcel.writeInt(top)
        parcel.writeInt(right)
        parcel.writeInt(bottom)
        parcel.writeInt(windowingMode)
        parcel.writeByte(if (isVisible) 1 else 0)
    }

    override fun describeContents(): Int = 0

    companion object CREATOR : Parcelable.Creator<FreeformTaskInfo> {
        const val WINDOWING_MODE_FREEFORM = 5

        override fun createFromParcel(parcel: Parcel): FreeformTaskInfo = FreeformTaskInfo(parcel)
        override fun newArray(size: Int): Array<FreeformTaskInfo?> = arrayOfNulls(size)
    }
}
