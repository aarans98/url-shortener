package com.urlshortener.events.model;

import com.google.gson.annotations.SerializedName;

public enum LinkEventType {
    @SerializedName("link_created") LINK_CREATED,
    @SerializedName("link_redirected") LINK_REDIRECTED,
    @SerializedName("link_not_found") LINK_NOT_FOUND
}
