package com.mohistmc.academy.client;

/**
 * 一个技能键在一刻之内发生的变化。
 *
 * @param rePressed 同一刻内松开后又按下
 * @param pressed 新的一次按下，包含 rePressed
 * @param tapped 同一刻内按下并松开
 */
record KeyEdge(boolean rePressed, boolean pressed, boolean tapped) {
    /**
     * @param clicked 这一刻收到过点击；按住键盘键时系统的自动连发也会产生点击
     * @param released 这一刻收到过真正的松开事件，用来和自动连发区分
     */
    static KeyEdge of(boolean wasDown, boolean down, boolean clicked, boolean released) {
        boolean rePressed = wasDown && down && clicked && released;
        return new KeyEdge(rePressed, (down || clicked) && !wasDown || rePressed, clicked && !down && !wasDown);
    }
}
