package com.cbs.game;

public final class Native {
    static {
        System.loadLibrary("cbs");
    }

    private Native() {}
    public static native void create(int region);
    public static native void destroy();
    public static native void step(float dt, float throttle, float brake, float steer, float handbrake);
    public static native void action(int code);
    public static native int fillObjects(float[] out);
    public static native void hud(float[] out);
    public static native void truckPose(float[] out);
    public static native void setWorld(byte[] data);
    public static native float netDist(float x, float z);
    public static native void netLines(float[] out);
    public static native void roadMap(float ox, float oz, byte[] out);
    public static native void stream(float x, float z, float[] out);
    public static native void fork(float dt, float drive, float steer, float lift, int grab, float[] out);
    public static native void terrainInfo(float[] out);
    public static native void terrainHeights(float[] out);
    public static native void mudInfo(float[] out);
    public static native void vegInfo(float[] out);
    public static native void setMapHeights(float[] h);
    public static native String message();
    public static native void setMoney(float m);
}
