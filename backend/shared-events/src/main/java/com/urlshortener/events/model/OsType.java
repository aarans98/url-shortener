package com.urlshortener.events.model;

import com.google.gson.annotations.SerializedName;

public enum OsType {
    @SerializedName("windows") WINDOWS,
    @SerializedName("macos") MACOS,
    @SerializedName("linux") LINUX,
    @SerializedName("android") ANDROID,
    @SerializedName("ios") IOS,
    @SerializedName("other") OTHER,
    @SerializedName("unknown") UNKNOWN
}
