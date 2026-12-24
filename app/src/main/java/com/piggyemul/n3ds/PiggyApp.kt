package com.piggyemul.n3ds

import android.app.Application

/** 모든 프로세스(앱·게임·리컴파일)에서 가장 먼저: 화면 언어를 정한다. */
class PiggyApp : Application() {
    override fun onCreate() {
        super.onCreate()
        L.init(this)
    }
}
