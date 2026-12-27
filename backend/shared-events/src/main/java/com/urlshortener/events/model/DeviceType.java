package com.urlshortener.events.model;

import com.google.gson.annotations.SerializedName;

public enum DeviceType {
    @SerializedName("desktop") DESKTOP,
    @SerializedName("mobile") MOBILE,
    @SerializedName("tablet") TABLET,
    @SerializedName("unknown") UNKNOWN
}
