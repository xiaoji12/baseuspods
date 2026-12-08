package com.xiaoji.baseuspods.core

import android.os.Parcel
import android.os.Parcelable

data class PodParams(
    val battery: Int = 0,
    val isCharging: Boolean = false,
    val isConnected: Boolean = false,
) : Parcelable {
    override fun describeContents(): Int = 0
    override fun writeToParcel(dest: Parcel, flags: Int) {
        dest.writeInt(battery)
        dest.writeInt(if (isCharging) 1 else 0)
        dest.writeInt(if (isConnected) 1 else 0)
    }

    companion object CREATOR : Parcelable.Creator<PodParams> {
        override fun createFromParcel(source: Parcel) = PodParams(
            battery = source.readInt(),
            isCharging = source.readInt() != 0,
            isConnected = source.readInt() != 0,
        )

        override fun newArray(size: Int) = arrayOfNulls<PodParams>(size)
    }
}

/** Left/Right earbud battery snapshot (Baseus Bass BC1 Lite has no case battery). */
data class BatteryParams(
    val left: PodParams? = null,
    val right: PodParams? = null,
) : Parcelable {
    override fun describeContents(): Int = 0
    override fun writeToParcel(dest: Parcel, flags: Int) {
        writePod(dest, left)
        writePod(dest, right)
    }

    private fun writePod(dest: Parcel, pod: PodParams?) {
        if (pod == null) {
            dest.writeInt(0)
        } else {
            dest.writeInt(1)
            pod.writeToParcel(dest, 0)
        }
    }

    companion object CREATOR : Parcelable.Creator<BatteryParams> {
        private fun readPod(source: Parcel): PodParams? =
            if (source.readInt() == 1) PodParams.createFromParcel(source) else null

        override fun createFromParcel(source: Parcel) = BatteryParams(
            left = readPod(source),
            right = readPod(source),
        )

        override fun newArray(size: Int) = arrayOfNulls<BatteryParams>(size)
    }
}
