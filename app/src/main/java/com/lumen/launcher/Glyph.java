package com.lumen.launcher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

/**
 * Line icons in the iOS Settings style, drawn from paths (no emoji, no bitmaps, no 3D). Each glyph is drawn on a
 * 24 unit grid and scaled to the view. Optionally sits on a coloured rounded-square badge.
 */
final class Glyph extends View {
    static final int GEAR = 0, LOCK = 1, MOON = 2, BOLT = 3, GRID = 4, SHIELD = 5, DOWNLOAD = 6, SEARCH = 7,
            BELL = 8, SPARK = 9, BATTERY = 10, EYEOFF = 11, GAME = 12, WRENCH = 13, PHONE = 14, CHAT = 15,
            FOLDER = 16, CALC = 17, CLOCK = 18, NOTE = 19, WIFI = 20, BLUETOOTH = 21, SUN = 22, VOLUME = 23,
            TORCH = 24, BACK = 25, HOME = 26, CHEVRON = 27, BRUSH = 28, GLOBE = 29, CAMERA = 30, PHOTOS = 31,
            MUSIC = 32, COMPASS = 33, CHECK = 34, INFO = 35, TRASH = 36, POWER = 37;

    private final int type;
    private final int badge; // 0 = none
    private int color;
    private boolean circle;

    /** Round badge instead of the iOS rounded square (Material look). */
    Glyph circle() {
        circle = true;
        return this;
    }
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF r = new RectF();

    Glyph(Context c, int type, int color, int badgeColor) {
        super(c);
        this.type = type;
        this.color = color;
        this.badge = badgeColor;
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
    }

    void setColor(int c) {
        color = c;
        invalidate();
    }

    private static final String[] SF = new String[40];

    static {
        SF[GEAR] = "gearshape.fill"; SF[LOCK] = "lock.fill"; SF[MOON] = "moon.fill"; SF[BOLT] = "bolt.fill";
        SF[GRID] = "square.grid.2x2.fill"; SF[SHIELD] = "shield.fill"; SF[DOWNLOAD] = "arrow.down.circle.fill";
        SF[SEARCH] = "magnifyingglass"; SF[BELL] = "bell.fill"; SF[SPARK] = "sparkles"; SF[BATTERY] = "battery.100percent";
        SF[EYEOFF] = "eye.slash.fill"; SF[GAME] = "gamecontroller.fill"; SF[WRENCH] = "wrench.and.screwdriver.fill";
        SF[PHONE] = "phone.fill"; SF[CHAT] = "message.fill"; SF[FOLDER] = "folder.fill"; SF[CALC] = "plus.forwardslash.minus";
        SF[CLOCK] = "clock.fill"; SF[NOTE] = "note.text"; SF[WIFI] = "wifi"; SF[SUN] = "sun.max.fill";
        SF[VOLUME] = "speaker.wave.2.fill"; SF[TORCH] = "flashlight.on.fill"; SF[BACK] = "chevron.left"; SF[HOME] = "house.fill";
        SF[CHEVRON] = "chevron.right"; SF[BRUSH] = "paintbrush.fill"; SF[GLOBE] = "globe"; SF[CAMERA] = "camera.fill";
        SF[PHOTOS] = "photo.fill"; SF[MUSIC] = "music.note"; SF[CHECK] = "checkmark"; SF[INFO] = "info.circle";
        SF[TRASH] = "trash.fill"; SF[POWER] = "power";
    }

    @Override
    protected void onDraw(Canvas cv) {
        float w = getWidth();
        float h = getHeight();
        if (badge != 0) {
            Paint f = new Paint(Paint.ANTI_ALIAS_FLAG);
            f.setColor(badge);
            r.set(0, 0, w, h);
            cv.drawRoundRect(r, circle ? w / 2f : w * 0.24f, circle ? w / 2f : w * 0.24f, f);
        }
        String sf = type >= 0 && type < SF.length ? SF[type] : null;
        if (sf != null && Sf.has(getContext(), sf)) {
            float box = Math.min(w, h) * (badge != 0 ? 0.56f : 0.9f);
            Sf.draw(getContext(), cv, sf, w / 2f, h / 2f, box, color);
            return;
        }
        float s = Math.min(w, h) / 24f;
        float inset = badge != 0 ? 0.2f : 0f;
        cv.save();
        cv.translate(w * inset, h * inset);
        cv.scale(s * (1f - 2 * inset), s * (1f - 2 * inset));
        p.setColor(color);
        p.setStrokeWidth(1.9f);
        p.setStyle(Paint.Style.STROKE);
        path.reset();
        shape(cv);
        cv.restore();
    }

    private void line(Canvas cv, float a, float b, float c, float d) {
        cv.drawLine(a, b, c, d, p);
    }

    private void shape(Canvas cv) {
        switch (type) {
            case GEAR:
                cv.drawCircle(12, 12, 3.2f, p);
                cv.drawCircle(12, 12, 7.5f, p);
                for (int i = 0; i < 8; i++) {
                    double a = i * Math.PI / 4;
                    line(cv, (float) (12 + Math.cos(a) * 7.5), (float) (12 + Math.sin(a) * 7.5),
                            (float) (12 + Math.cos(a) * 10), (float) (12 + Math.sin(a) * 10));
                }
                break;
            case LOCK:
                r.set(5, 11, 19, 21);
                cv.drawRoundRect(r, 2.5f, 2.5f, p);
                r.set(8, 3, 16, 15);
                cv.drawArc(r, 180, 180, false, p);
                line(cv, 8, 9, 8, 11);
                line(cv, 16, 9, 16, 11);
                break;
            case MOON:
                r.set(4, 4, 20, 20);
                path.addArc(r, 70, 240);
                r.set(8, 2, 22, 16);
                path.arcTo(r, 190, -230, false);
                cv.drawPath(path, p);
                break;
            case BOLT:
                path.moveTo(13, 2);
                path.lineTo(5, 13.5f);
                path.lineTo(11, 13.5f);
                path.lineTo(10, 22);
                path.lineTo(19, 10);
                path.lineTo(13, 10);
                path.close();
                cv.drawPath(path, p);
                break;
            case GRID:
                for (int i = 0; i < 2; i++) {
                    for (int j = 0; j < 2; j++) {
                        r.set(4 + i * 9, 4 + j * 9, 11 + i * 9, 11 + j * 9);
                        cv.drawRoundRect(r, 2, 2, p);
                    }
                }
                break;
            case SHIELD:
                path.moveTo(12, 3);
                path.lineTo(20, 6);
                path.lineTo(20, 12);
                path.quadTo(20, 18.5f, 12, 21.5f);
                path.quadTo(4, 18.5f, 4, 12);
                path.lineTo(4, 6);
                path.close();
                cv.drawPath(path, p);
                break;
            case DOWNLOAD:
                line(cv, 12, 4, 12, 15);
                line(cv, 7.5f, 10.5f, 12, 15);
                line(cv, 16.5f, 10.5f, 12, 15);
                line(cv, 5, 19.5f, 19, 19.5f);
                break;
            case SEARCH:
                cv.drawCircle(10.5f, 10.5f, 6, p);
                line(cv, 15, 15, 20, 20);
                break;
            case BELL:
                path.moveTo(6, 17);
                path.lineTo(6, 11);
                r.set(6, 4.5f, 18, 16.5f);
                path.arcTo(r, 180, 180, false);
                path.lineTo(18, 17);
                path.close();
                cv.drawPath(path, p);
                line(cv, 4.5f, 17, 19.5f, 17);
                line(cv, 10.5f, 20.5f, 13.5f, 20.5f);
                break;
            case SPARK:
                path.moveTo(12, 3);
                path.quadTo(12.8f, 11.2f, 21, 12);
                path.quadTo(12.8f, 12.8f, 12, 21);
                path.quadTo(11.2f, 12.8f, 3, 12);
                path.quadTo(11.2f, 11.2f, 12, 3);
                cv.drawPath(path, p);
                break;
            case BATTERY:
                r.set(3, 7.5f, 19, 16.5f);
                cv.drawRoundRect(r, 2.5f, 2.5f, p);
                line(cv, 21.5f, 10.5f, 21.5f, 13.5f);
                p.setStyle(Paint.Style.FILL);
                r.set(5.2f, 9.7f, 12, 14.3f);
                cv.drawRoundRect(r, 1, 1, p);
                p.setStyle(Paint.Style.STROKE);
                break;
            case EYEOFF:
                path.moveTo(2.5f, 12);
                path.quadTo(12, 3, 21.5f, 12);
                path.quadTo(12, 21, 2.5f, 12);
                cv.drawPath(path, p);
                cv.drawCircle(12, 12, 3, p);
                line(cv, 4, 4, 20, 20);
                break;
            case GAME:
                r.set(2.5f, 7, 21.5f, 17.5f);
                cv.drawRoundRect(r, 5, 5, p);
                line(cv, 7.5f, 10, 7.5f, 14.5f);
                line(cv, 5.25f, 12.25f, 9.75f, 12.25f);
                cv.drawCircle(15.5f, 10.8f, 0.9f, p);
                cv.drawCircle(17.8f, 13.5f, 0.9f, p);
                break;
            case WRENCH:
                line(cv, 5, 19, 13, 11);
                cv.drawCircle(16.5f, 7.5f, 4, p);
                break;
            case PHONE:
                path.moveTo(6, 3.5f);
                path.lineTo(9.5f, 3.5f);
                path.lineTo(11, 8);
                path.lineTo(8.8f, 9.8f);
                path.quadTo(10.2f, 13.8f, 14.2f, 15.2f);
                path.lineTo(16, 13);
                path.lineTo(20.5f, 14.5f);
                path.lineTo(20.5f, 18);
                path.quadTo(12, 21.5f, 3.5f, 6);
                path.close();
                cv.drawPath(path, p);
                break;
            case CHAT:
                r.set(3.5f, 4.5f, 20.5f, 16.5f);
                cv.drawRoundRect(r, 5, 5, p);
                path.moveTo(8, 16.5f);
                path.lineTo(7, 20.5f);
                path.lineTo(12, 16.5f);
                cv.drawPath(path, p);
                break;
            case FOLDER:
                path.moveTo(3.5f, 7);
                path.lineTo(3.5f, 18);
                path.lineTo(20.5f, 18);
                path.lineTo(20.5f, 8.5f);
                path.lineTo(11, 8.5f);
                path.lineTo(9.5f, 6);
                path.lineTo(5, 6);
                path.close();
                cv.drawPath(path, p);
                break;
            case CALC:
                r.set(5, 3, 19, 21);
                cv.drawRoundRect(r, 3, 3, p);
                line(cv, 8.5f, 7.5f, 15.5f, 7.5f);
                line(cv, 9, 12, 9.1f, 12);
                line(cv, 12, 12, 12.1f, 12);
                line(cv, 15, 12, 15.1f, 12);
                line(cv, 9, 16, 9.1f, 16);
                line(cv, 12, 16, 12.1f, 16);
                line(cv, 15, 16, 15.1f, 16);
                break;
            case CLOCK:
                cv.drawCircle(12, 12, 9, p);
                line(cv, 12, 7, 12, 12);
                line(cv, 12, 12, 15.5f, 14);
                break;
            case NOTE:
                r.set(5, 3.5f, 19, 20.5f);
                cv.drawRoundRect(r, 3, 3, p);
                line(cv, 8.5f, 9, 15.5f, 9);
                line(cv, 8.5f, 13, 15.5f, 13);
                line(cv, 8.5f, 17, 12.5f, 17);
                break;
            case WIFI:
                r.set(3, 3, 21, 21);
                cv.drawArc(r, 225, 90, false, p);
                r.set(6, 7, 18, 19);
                cv.drawArc(r, 225, 90, false, p);
                r.set(9, 11, 15, 17);
                cv.drawArc(r, 225, 90, false, p);
                cv.drawCircle(12, 17.5f, 0.8f, p);
                break;
            case BLUETOOTH:
                path.moveTo(6.5f, 8);
                path.lineTo(17, 16.5f);
                path.lineTo(12, 21);
                path.lineTo(12, 3);
                path.lineTo(17, 7.5f);
                path.lineTo(6.5f, 16);
                cv.drawPath(path, p);
                break;
            case SUN:
                cv.drawCircle(12, 12, 4, p);
                for (int i = 0; i < 8; i++) {
                    double a = i * Math.PI / 4;
                    line(cv, (float) (12 + Math.cos(a) * 7), (float) (12 + Math.sin(a) * 7),
                            (float) (12 + Math.cos(a) * 9.5), (float) (12 + Math.sin(a) * 9.5));
                }
                break;
            case VOLUME:
                path.moveTo(4, 9.5f);
                path.lineTo(8, 9.5f);
                path.lineTo(13, 5);
                path.lineTo(13, 19);
                path.lineTo(8, 14.5f);
                path.lineTo(4, 14.5f);
                path.close();
                cv.drawPath(path, p);
                r.set(11, 8, 19, 16);
                cv.drawArc(r, -50, 100, false, p);
                break;
            case TORCH:
                path.moveTo(8, 3);
                path.lineTo(16, 3);
                path.lineTo(15, 9);
                path.lineTo(9, 9);
                path.close();
                cv.drawPath(path, p);
                r.set(9, 9, 15, 21);
                cv.drawRoundRect(r, 2, 2, p);
                break;
            case BACK:
                path.moveTo(15, 5);
                path.lineTo(8, 12);
                path.lineTo(15, 19);
                cv.drawPath(path, p);
                break;
            case HOME:
                path.moveTo(4, 11);
                path.lineTo(12, 4);
                path.lineTo(20, 11);
                path.lineTo(20, 20);
                path.lineTo(4, 20);
                path.close();
                cv.drawPath(path, p);
                break;
            case CHEVRON:
                path.moveTo(9, 5);
                path.lineTo(16, 12);
                path.lineTo(9, 19);
                cv.drawPath(path, p);
                break;
            case BRUSH:
                line(cv, 5, 19, 14, 10);
                r.set(10, 3, 21, 14);
                cv.drawArc(r, 100, 260, false, p);
                break;
            case GLOBE:
                cv.drawCircle(12, 12, 9, p);
                r.set(8, 3, 16, 21);
                cv.drawOval(r, p);
                line(cv, 3, 12, 21, 12);
                break;
            case CAMERA:
                r.set(3, 7, 21, 19.5f);
                cv.drawRoundRect(r, 3, 3, p);
                cv.drawCircle(12, 13.2f, 3.6f, p);
                path.moveTo(8, 7);
                path.lineTo(9.6f, 4.5f);
                path.lineTo(14.4f, 4.5f);
                path.lineTo(16, 7);
                cv.drawPath(path, p);
                break;
            case PHOTOS:
                for (int i = 0; i < 6; i++) {
                    double a = i * Math.PI / 3;
                    cv.drawCircle((float) (12 + Math.cos(a) * 4.6), (float) (12 + Math.sin(a) * 4.6), 4.2f, p);
                }
                break;
            case MUSIC:
                line(cv, 9, 18, 9, 6);
                line(cv, 9, 6, 19, 4);
                line(cv, 19, 4, 19, 16);
                cv.drawCircle(6.6f, 18, 2.5f, p);
                cv.drawCircle(16.6f, 16, 2.5f, p);
                break;
            case COMPASS:
                cv.drawCircle(12, 12, 9, p);
                path.moveTo(16, 8);
                path.lineTo(13.2f, 13.2f);
                path.lineTo(8, 16);
                path.lineTo(10.8f, 10.8f);
                path.close();
                cv.drawPath(path, p);
                break;
            case CHECK:
                path.moveTo(5, 12.5f);
                path.lineTo(10, 17.5f);
                path.lineTo(19, 7);
                cv.drawPath(path, p);
                break;
            case INFO:
                cv.drawCircle(12, 12, 9, p);
                line(cv, 12, 11, 12, 17);
                line(cv, 12, 7.4f, 12.1f, 7.4f);
                break;
            case TRASH:
                line(cv, 4.5f, 7, 19.5f, 7);
                path.moveTo(6.5f, 7);
                path.lineTo(7.5f, 20);
                path.lineTo(16.5f, 20);
                path.lineTo(17.5f, 7);
                cv.drawPath(path, p);
                line(cv, 9.5f, 7, 9.5f, 4.5f);
                line(cv, 9.5f, 4.5f, 14.5f, 4.5f);
                line(cv, 14.5f, 4.5f, 14.5f, 7);
                break;
            case POWER:
                r.set(5, 5, 19, 19);
                cv.drawArc(r, -60, 300, false, p);
                line(cv, 12, 3, 12, 11);
                break;
            default:
                cv.drawCircle(12, 12, 8, p);
        }
    }
}
