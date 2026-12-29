package com.geatalius.vietlisten;

final class Sentence {
    final String id, level, vi, ko, topic;

    Sentence(String id, String level, String vi, String ko, String topic) {
        this.id = id;
        this.level = level;
        this.vi = vi;
        this.ko = ko;
        this.topic = topic;
    }
}
