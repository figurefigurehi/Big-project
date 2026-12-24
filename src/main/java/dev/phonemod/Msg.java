package dev.phonemod;

public class Msg {
    public final boolean mine;
    public final String kind; // text or image
    public final String data;
    private Media.Picture picture;
    private boolean broken;

    public Msg(boolean mine, String kind, String data) {
        this.mine = mine;
        this.kind = kind;
        this.data = data;
    }

    public Media.Picture picture() {
        if (picture == null && !broken) {
            picture = Media.load(data);
            broken = picture == null;
        }
        return picture;
    }

    public void release() {
        if (picture != null) picture.release();
        picture = null;
    }
}
