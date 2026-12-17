package com.libraryseat.app;

import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.os.VibrationEffect;
import android.os.VibratorManager;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.TextView;

import androidx.activity.ComponentActivity;
import androidx.activity.OnBackPressedCallback;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.libraryseat.app.Tutorial.Look;
import com.libraryseat.app.Tutorial.Step;
import com.libraryseat.app.databinding.ViewTutorialBinding;

import java.util.Locale;

/**
 * 쁘띠의 사용 설명서 오버레이 (Spotlight Tutorial).
 *
 * 화면 맨 위(android.R.id.content)에 덮는 반투명 막이다.
 * - 강조할 버튼 자리만 구멍을 뚫어 밝게 보이고, 그 구멍을 누른 터치만 아래 실제 화면으로 넘긴다.
 *   나머지 터치는 막는다 (잘못 눌러도 경고는 없다).
 * - 매 프레임 그리기 직전(OnPreDrawListener)에 대상 버튼의 실제 위치·크기를 다시 재서
 *   화면 크기·스크롤·레이아웃 변화에도 강조 위치가 맞는다.
 * - 쁘띠의 대화창(작은 얼굴 / 큰 전신), NFC 드래그 체험, 가상 NFC 태그 버튼, 진행 바, 건너뛰기를 그린다.
 *
 * 강조 대상은 화면마다 다른 레이아웃에 있어서 Activity에서 id로 찾는다 (findViewById).
 */
final class TutorialOverlay extends FrameLayout {

    private static final float DIM_TALK = .6f;
    /** 첫 인사·규칙·마지막 인사: 무대처럼 거의 검은 화면에 쁘띠만 조명을 받는다 */
    private static final float DIM_BIG = 1f;
    private static final float DIM_SERIOUS = 1f;
    /** 기능 설명 완료 대사는 잠깐 보여 준 뒤 저절로 넘어간다 (탭하면 바로) */
    private static final long AUTO_NEXT_MS = 1800;

    private final Activity activity;
    private final ViewTutorialBinding b;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final float dp;

    private final Paint dim = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint spot = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int[] at = new int[2];
    private final Path path = new Path();
    private final RectF hole = new RectF();
    private final RectF tmp = new RectF();
    private boolean hasHole;
    /** 구멍을 누른 터치를 실제 화면으로 넘길지 (실제 버튼을 누르는 단계) */
    private boolean passThrough;
    private boolean passing;
    private float dimAlpha = DIM_TALK;

    @Nullable private Step step;
    private String[] lines = new String[0];
    private int line;
    private boolean rendered;
    private boolean released;
    private long lineShownAt;
    private boolean scrolled;
    private int insetTop;

    private boolean typing;
    @Nullable private TextView typingView;
    private String full = "";
    private final Runnable typer = this::typeNext;
    private int typed;
    private int perChar;

    private boolean dropped;
    private float downX, downY;

    @Nullable private ValueAnimator dimAnim;
    @Nullable private ObjectAnimator shakeAnim;
    @Nullable private OnBackPressedCallback back;
    private final ViewTreeObserver.OnPreDrawListener preDraw = () -> {
        updateHole();
        placeTalk(false); // 대화창 높이(대사 줄 수)·강조 위치가 바뀌어도 바로 맞춘다
        return true;
    };

    // ===== 붙이기 / 찾기 =====

    @Nullable
    static TutorialOverlay of(Activity activity) {
        View content = activity.getWindow().getDecorView().findViewById(android.R.id.content);
        Object tag = content == null ? null : content.getTag(R.id.tutorial_overlay);
        return tag instanceof TutorialOverlay ? (TutorialOverlay) tag : null;
    }

    static TutorialOverlay attach(Activity activity) {
        TutorialOverlay overlay = of(activity);
        if (overlay != null) return overlay;
        ViewGroup content = activity.getWindow().getDecorView().findViewById(android.R.id.content);
        overlay = new TutorialOverlay(activity);
        content.addView(overlay, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        content.setTag(R.id.tutorial_overlay, overlay);
        ViewCompat.requestApplyInsets(overlay);
        return overlay;
    }

    private TutorialOverlay(Activity activity) {
        super(activity);
        this.activity = activity;
        dp = getResources().getDisplayMetrics().density;
        setWillNotDraw(false);
        setClickable(true);
        setElevation(100 * dp);
        b = ViewTutorialBinding.inflate(LayoutInflater.from(activity), this);

        ring.setStyle(Paint.Style.STROKE);
        ring.setStrokeWidth(2.5f * dp);
        ring.setColor(Color.argb(230, 255, 244, 223));

        setOnClickListener(v -> onTap());
        b.talkCard.setOnClickListener(v -> onTap());
        b.bigPanel.setOnClickListener(v -> onTap());
        b.bigButton.setOnClickListener(v -> {
            if (step != null && !typing) Tutorial.next(activity, step);
        });
        b.tagButton.setOnClickListener(v -> {
            if (step != null) Tutorial.openTag(activity, step);
        });
        b.skip.setOnClickListener(v -> confirmSkip());
        b.dragPhone.setOnTouchListener(this::dragPhone);
        b.bar.addOnLayoutChangeListener((v, l, t, r, bt, ol, ot, or, ob) -> placeTalk(true));


        ViewCompat.setOnApplyWindowInsetsListener(this, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            insetTop = bars.top;
            b.bar.setPadding(b.bar.getPaddingLeft(), 0, b.bar.getPaddingRight(), bars.bottom);
            placeTalk(true);
            return insets;
        });

        // 튜토리얼 중 뒤로 가기는 막는다 (단계가 꼬이지 않게). 나가려면 건너뛰기
        if (activity instanceof ComponentActivity) {
            back = new OnBackPressedCallback(true) {
                @Override public void handleOnBackPressed() {
                }
            };
            ((ComponentActivity) activity).getOnBackPressedDispatcher().addCallback((ComponentActivity) activity, back);
        }
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        getViewTreeObserver().addOnPreDrawListener(preDraw);
    }

    @Override protected void onDetachedFromWindow() {
        getViewTreeObserver().removeOnPreDrawListener(preDraw);
        super.onDetachedFromWindow();
    }

    // ===== 단계 표시 =====

    void show(Step next) {
        if (released) return;
        if (next == step && rendered) return; // 같은 단계를 두 번 그리지 않는다 (화면 복귀 등)
        Look before = step == null ? null : step.look;
        if (next != step) {
            step = next;
            lines = lines(next);
            line = 0;
        }
        bringToFront();
        render(before != null && before != next.look);
    }

    private void render(boolean fade) {
        Step s = step;
        if (s == null) return;
        stopTyping();
        rendered = true;
        boolean last = line == lines.length - 1;
        boolean big = s.look == Look.BIG || s.look == Look.RULES;
        boolean serious = s == Step.RULES && line > 0;

        b.bigPanel.setVisibility(big ? VISIBLE : GONE);
        b.talkCard.setVisibility(big ? GONE : VISIBLE);
        b.dragPanel.setVisibility(s.look == Look.DRAG ? VISIBLE : GONE);
        b.tagButton.setVisibility(s.tag() ? VISIBLE : GONE);
        passThrough = s.act && s.look == Look.TALK && !s.tag();
        animateDim(serious ? DIM_SERIOUS : big ? DIM_BIG : DIM_TALK);

        if (big) {
            b.bigImage.setImageResource(image(s, line));
            styleBubble(b.bigLine, serious);
            b.bigButton.setVisibility(GONE);
            b.bigButton.setText(s == Step.INTRO ? R.string.tut_start : R.string.tut_begin);
            type(b.bigLine, lines[line], typingMs(s, line));
            if (serious && line == 1) shake();
            b.bigImage.setAlpha(0f);
            b.bigImage.animate().alpha(1f).setDuration(350).start();
        } else {
            face(image(s, line));
            b.talkNext.setVisibility(!s.act || !last ? VISIBLE : INVISIBLE);
            type(b.talkLine, lines[line], 0);
        }
        if (s.look == Look.DRAG) resetPhone();
        if (!s.act && !big && last && s.screen == Tutorial.Screen.NFC) {
            Step expected = s;
            handler.postDelayed(() -> {
                if (step == expected) Tutorial.next(activity, expected);
            }, AUTO_NEXT_MS);
        }
        if (fade) {
            View panel = big ? b.bigPanel : b.talkCard;
            panel.setAlpha(0f);
            panel.animate().alpha(1f).setDuration(420).start();
        }
        scrolled = false;
        lineShownAt = SystemClock.uptimeMillis();
        hasHole = false;
        updateHole();
        placeTalk(true);
        invalidate();
    }

    /** 대화창·빈 곳을 눌렀을 때: 타이핑 중이면 전체 출력, 아니면 다음 대사 / 다음 단계 */
    private void onTap() {
        Step s = step;
        if (s == null) return;
        if (typing) {
            finishTyping();
            return;
        }
        if (SystemClock.uptimeMillis() - lineShownAt < 350) return; // 연속 터치로 여러 번 넘어가지 않게
        if (line < lines.length - 1) {
            line++;
            render(false);
            return;
        }
        // 버튼을 직접 눌러야 하는 단계, 버튼으로 끝나는 큰 화면은 탭으로 넘기지 않는다
        if (s.act || s.look == Look.BIG) return;
        Tutorial.next(activity, s);
    }

    void pause() {
        stopTyping();
        handler.removeCallbacksAndMessages(null);
        if (dimAnim != null) dimAnim.cancel();
        if (shakeAnim != null) {
            shakeAnim.cancel();
            ((View) getParent()).setTranslationX(0f);
        }
        b.dragPhone.animate().cancel();
        b.nfcRing.animate().cancel();
        rendered = false; // 다시 보일 때 현재 대사부터 다시 그린다
    }

    void release() {
        pause();
        released = true;
        if (back != null) back.remove();
    }

    private void confirmSkip() {
        new AlertDialog.Builder(activity)
                .setTitle(R.string.tut_skip_title)
                .setMessage(R.string.tut_skip_message)
                .setPositiveButton(R.string.tut_skip, (d, w) -> Tutorial.end(activity))
                .setNegativeButton(R.string.tut_skip_cancel, null)
                .show();
    }

    // ===== 대사 · 이미지 =====

    private String[] lines(Step s) {
        String[] raw = getResources().getStringArray(s.lines);
        Object[] args = null;
        if (s == Step.OUT_DONE) {
            args = new Object[]{span(AppConfig.RETURN_LIMIT_MS)};
        } else if (s == Step.EXTEND_CHOOSE) {
            args = new Object[]{span(AppConfig.EXTEND_WINDOW_MS)};
        }
        if (args == null) return raw;
        String[] out = new String[raw.length];
        for (int i = 0; i < raw.length; i++) out[i] = String.format(Locale.KOREA, raw[i], args);
        return out;
    }

    /** 2시간 / 30분 같은 짧은 기간 표시 (시연 모드의 축소 값도 그대로) */
    private String span(long ms) {
        long minutes = ms / 60000L;
        if (minutes >= 60 && minutes % 60 == 0) return getContext().getString(R.string.tut_hours, minutes / 60);
        if (minutes > 0) return getContext().getString(R.string.tut_minutes, minutes);
        return getContext().getString(R.string.tut_seconds, ms / 1000L);
    }

    /** 기존 캐릭터 이미지를 다시 쓴다 (튜토리얼 전용 이미지 없음) */
    private static int image(Step s, int line) {
        switch (s) {
            case INTRO: return R.drawable.chi_gratitude;
            case OUTRO: return R.drawable.chi_joy;
            case RULES: return line == 0 ? R.drawable.chi_base : R.drawable.chi_guard;
            case RULES_AFTER: return R.drawable.chi_peace;
            case CHECKIN_DONE: case BACK_DONE: case EXTEND_DONE: case LEAVE_DONE: return R.drawable.chi_joy;
            default: return R.drawable.chi_base;
        }
    }

    /** 글자당 타이핑 시간 (0이면 즉시 출력) */
    private static int typingMs(Step s, int line) {
        if (s == Step.INTRO || s == Step.OUTRO) return 45;  // 부드러운 타이핑
        if (s == Step.RULES && line == 0) return 95;         // 규칙 도입: 느리게
        return 0;                                            // 기능 설명·본성 노출: 즉시
    }

    /** 작은 얼굴: 전신 이미지에서 얼굴 부분만 동그랗게 보여 준다 */
    private void face(int res) {
        b.face.setImageResource(res);
        b.face.post(() -> {
            int w = b.face.getWidth();
            if (w == 0) return;
            float s = w / 520f;
            Matrix m = new Matrix();
            m.setScale(s, s);
            m.postTranslate(w / 2f - 530 * s, w / 2f - 340 * s);
            b.face.setImageMatrix(m);
        });
    }

    /** 말풍선 색·글꼴: 평소는 천사 모드 말풍선, 본성 노출은 악마 모드(붉은 바탕·궁서체) */
    private void styleBubble(TextView view, boolean serious) {
        view.setBackgroundTintList(serious ? ColorStateList.valueOf(0xffa42032) : null);
        view.setTextColor(serious ? Color.WHITE : 0xff432e23);
        view.setTypeface(getResources().getFont(serious ? R.font.gungsuh : R.font.jua));
    }

    // ===== 타이핑 효과 =====

    private void type(TextView view, String text, int msPerChar) {
        stopTyping();
        typingView = view;
        full = text;
        if (msPerChar <= 0) {
            view.setText(text);
            onTyped();
            return;
        }
        typing = true;
        typed = 0;
        perChar = msPerChar;
        showTyped();
        handler.postDelayed(typer, 150);
    }

    private void typeNext() {
        if (!typing) return;
        typed++;
        showTyped();
        if (typed >= full.length()) {
            typing = false;
            onTyped();
            return;
        }
        char c = full.charAt(typed - 1);
        handler.postDelayed(typer, c == '.' || c == '!' || c == '?' ? perChar * 3L : perChar);
    }

    /** 아직 안 나온 글자는 투명하게 두어 말풍선 크기가 흔들리지 않게 한다 */
    private void showTyped() {
        if (typingView == null) return;
        SpannableString text = new SpannableString(full);
        if (typed < full.length()) {
            text.setSpan(new ForegroundColorSpan(Color.TRANSPARENT), typed, full.length(),
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        typingView.setText(text);
    }

    private void finishTyping() {
        stopTyping();
        if (typingView != null) typingView.setText(full);
        onTyped();
    }

    private void stopTyping() {
        typing = false;
        handler.removeCallbacks(typer);
    }

    private void onTyped() {
        Step s = step;
        if (s != null && s.look == Look.BIG && line == lines.length - 1) {
            b.bigButton.setVisibility(VISIBLE);
            b.bigButton.setAlpha(0f);
            b.bigButton.animate().alpha(1f).setDuration(250).start();
        }
    }

    // ===== 연출 =====

    private void animateDim(float to) {
        if (dimAnim != null) dimAnim.cancel();
        dimAnim = ValueAnimator.ofFloat(dimAlpha, to).setDuration(400);
        dimAnim.addUpdateListener(a -> {
            dimAlpha = (float) a.getAnimatedValue();
            invalidate();
        });
        dimAnim.start();
    }

    /** 짧은 화면 흔들림 (본성 노출 순간 한 번) */
    private void shake() {
        View content = (View) getParent();
        if (shakeAnim != null) shakeAnim.cancel();
        shakeAnim = ObjectAnimator.ofFloat(content, View.TRANSLATION_X,
                0, 12 * dp, -10 * dp, 8 * dp, -5 * dp, 2 * dp, 0).setDuration(380);
        shakeAnim.start();
    }

    // ===== 강조 구멍 =====

    private void updateHole() {
        Step s = step;
        if (s == null) return;
        boolean has = targetRect(tmp);
        if (has) tmp.inset(-6 * dp, -6 * dp);
        if (has != hasHole || has && !tmp.equals(hole)) {
            hasHole = has;
            hole.set(tmp);
            placeTalk(false);
            invalidate();
        }
    }

    private boolean targetRect(RectF out) {
        Step s = step;
        if (s == null) return false;
        if (s.tag()) return b.tagButton.getWidth() > 0 && bounds(b.tagButton, out);
        View v = target(s);
        if (v == null || !v.isShown() || v.getWidth() == 0) return false;
        if (!scrolled) {
            // 대상이 화면 밖(스크롤 아래)에 있으면 보이게 스크롤
            scrolled = true;
            v.requestRectangleOnScreen(new Rect(0, 0, v.getWidth(), v.getHeight()), false);
        }
        bounds(v, out);
        if (s == Step.SEATS && v instanceof SeatMapView) {
            RectF seat = new RectF();
            if (!((SeatMapView) v).seatBounds(Tutorial.SEAT, seat)) return false;
            out.set(out.left + seat.left, out.top + seat.top, out.left + seat.right, out.top + seat.bottom);
        }
        return true;
    }

    /** 지금 강조할 실제 화면의 뷰 */
    @Nullable
    private View target(Step s) {
        switch (s) {
            case SEATS_TILE: return find(R.id.tileSeats);
            case RANKING_TILE: return find(R.id.tileRanking);
            case PROFILE_TILE: return find(R.id.tileProfile);
            case SEATS: return find(R.id.seatMap);
            case CHECKIN: return find(R.id.hourPicker);
            case CHECKIN_DONE: case OUT_DONE: case BACK_DONE: case EXTEND_DONE: case LEAVE_DONE:
                return find(R.id.tvMessage);
            case OUT_CHOOSE: return choice(R.string.action_go_out);
            case BACK_CHOOSE: return choice(R.string.action_come_back);
            case EXTEND_CHOOSE: {
                View picker = find(R.id.hourPicker);
                return picker != null && picker.isShown() ? picker : choice(R.string.action_extend);
            }
            case LEAVE_CHOOSE: return choice(R.string.action_check_out);
            case RANKING: return find(R.id.rvRanking);
            case PROFILE: {
                if (line >= 1) return find(R.id.rowGuide);
                View days = find(R.id.daysBox); // 출석·착석·순위·달력이 있는 카드
                return days == null ? null : (View) days.getParent().getParent();
            }
            default: return null;
        }
    }

    @Nullable
    private View find(int id) {
        return activity.findViewById(id);
    }

    /** 태그 화면의 선택 버튼 (외출/복귀/연장/퇴실) */
    @Nullable
    private View choice(int label) {
        View box = find(R.id.llChoices);
        if (!(box instanceof ViewGroup)) return null;
        String text = getContext().getString(label);
        ViewGroup group = (ViewGroup) box;
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            if (child instanceof TextView && text.contentEquals(((TextView) child).getText())) return child;
        }
        return null;
    }

    private boolean bounds(View v, RectF out) {
        int[] at = new int[2];
        int[] me = new int[2];
        v.getLocationInWindow(at);
        getLocationInWindow(me);
        out.set(at[0] - me[0], at[1] - me[1], at[0] - me[0] + v.getWidth(), at[1] - me[1] + v.getHeight());
        return true;
    }

    /**
     * 대화창 위치: 사용자가 눌러야 하는 곳(강조 구멍) 바로 위에 붙인다.
     * 위쪽 자리가 모자라면 바로 아래에 붙이고, 강조할 곳이 없으면 화면 아래(건너뛰기 위)에 둔다.
     */
    private void placeTalk(boolean force) {
        Step s = step;
        int gap = Math.round(12 * dp);
        int bar = b.bar.getHeight();
        LayoutParams tag = (LayoutParams) b.tagButton.getLayoutParams();
        if (tag.bottomMargin != bar + gap) {
            tag.bottomMargin = bar + gap;
            b.tagButton.setLayoutParams(tag);
        }

        int card = b.talkCard.getHeight();
        int minTop = insetTop + gap;
        int maxTop = Math.max(minTop, getHeight() - bar - gap - card);
        int top;
        if (s != null && s.look == Look.DRAG) {
            top = b.dragPanel.getTop() - gap - card;             // 드래그 체험 창 바로 위
        } else if (hasHole) {
            int above = Math.round(hole.top) - gap - card;
            top = above >= minTop ? above : Math.round(hole.bottom) + gap;
        } else {
            top = maxTop;                                        // 강조할 곳이 없으면 아래쪽
        }
        top = Math.max(minTop, Math.min(top, maxTop));

        // 레이아웃을 다시 하지 않고 바로 반영되도록 위치는 translationY로 옮긴다 (매 프레임 확인)
        if (force || b.talkCard.getTranslationY() != top) b.talkCard.setTranslationY(top);
    }

    @Override protected void onDraw(Canvas canvas) {
        path.reset();
        path.setFillType(Path.FillType.EVEN_ODD);
        path.addRect(0, 0, getWidth(), getHeight(), Path.Direction.CW);
        float r = 16 * dp;
        if (hasHole) path.addRoundRect(hole, r, r, Path.Direction.CW);
        dim.setColor(Color.argb(Math.round(dimAlpha * 255), 10, 14, 26));
        canvas.drawPath(path, dim);
        if (b.bigPanel.getVisibility() == VISIBLE && b.bigImage.getWidth() > 0) {
            // 무대 조명: 쁘띠 뒤로 둥근 빛
            b.bigImage.getLocationInWindow(at);
            int[] me = new int[2];
            getLocationInWindow(me);
            float cx = at[0] - me[0] + b.bigImage.getWidth() / 2f;
            float cy = at[1] - me[1] + b.bigImage.getHeight() * .62f;
            float radius = b.bigImage.getWidth() * .75f;
            int warm = step == Step.RULES && line > 0 ? 0x55d8dde8 : 0x66fff1d6;
            spot.setShader(new RadialGradient(cx, cy, radius, warm, warm & 0x00ffffff, Shader.TileMode.CLAMP));
            canvas.drawCircle(cx, cy, radius, spot);
        }
        if (hasHole) canvas.drawRoundRect(hole, r, r, ring);
    }

    // ===== 터치: 강조된 구멍만 아래 화면으로 =====

    @Override public boolean dispatchTouchEvent(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
            passing = passThrough && hasHole && hole.contains(e.getX(), e.getY()) && !overPanel(e);
        }
        if (passing) return false; // 아래의 실제 버튼이 받는다
        super.dispatchTouchEvent(e);
        return true;                // 나머지는 모두 막는다
    }

    private boolean overPanel(MotionEvent e) {
        View[] panels = {b.talkCard, b.bigPanel, b.dragPanel, b.tagButton, b.bar};
        for (View v : panels) {
            if (v.getVisibility() == VISIBLE && e.getX() >= v.getLeft() && e.getX() <= v.getRight()
                    && e.getY() >= v.getTop() + v.getTranslationY()
                    && e.getY() <= v.getBottom() + v.getTranslationY()) return true;
        }
        return false;
    }

    // ===== NFC 드래그 체험 =====

    private void resetPhone() {
        dropped = false;
        b.dragPhone.animate().cancel();
        b.dragPhone.setTranslationX(0f);
        b.dragPhone.setTranslationY(0f);
        b.dragPhone.setScaleX(1f);
        b.dragPhone.setScaleY(1f);
        b.nfcRing.setAlpha(0f);
        b.nfcSticker.setScaleX(1f);
        b.nfcSticker.setScaleY(1f);
        b.dragHint.setText(R.string.tut_drag_hint);
    }

    private boolean dragPhone(View phone, MotionEvent e) {
        if (dropped) return true;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = e.getRawX() - phone.getTranslationX();
                downY = e.getRawY() - phone.getTranslationY();
                phone.animate().cancel();
                phone.animate().scaleX(1.06f).scaleY(1.06f).setDuration(120).start();
                return true;
            case MotionEvent.ACTION_MOVE:
                phone.setTranslationX(e.getRawX() - downX);
                phone.setTranslationY(e.getRawY() - downY);
                float over = onSticker(phone) ? 1.08f : 1f;
                b.nfcSticker.setScaleX(over);
                b.nfcSticker.setScaleY(over);
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (e.getActionMasked() == MotionEvent.ACTION_UP && onSticker(phone)) {
                    tagged(phone);
                } else {
                    phone.animate().translationX(0f).translationY(0f).scaleX(1f).scaleY(1f)
                            .setDuration(280).setInterpolator(new OvershootInterpolator()).start();
                }
                return true;
            default:
                return false;
        }
    }

    private boolean onSticker(View phone) {
        View s = b.nfcSticker;
        float cx = phone.getX() + phone.getWidth() / 2f;
        float cy = phone.getY() + phone.getHeight() / 2f;
        float slop = 28 * dp;
        return cx > s.getX() - slop && cx < s.getX() + s.getWidth() + slop
                && cy > s.getY() - slop && cy < s.getY() + s.getHeight() + slop;
    }

    /** 태그 성공: 휴대폰을 태그 위에 붙이고, 짧은 진동과 인식 효과 뒤 이용 시간 화면으로 */
    private void tagged(View phone) {
        dropped = true;
        View s = b.nfcSticker;
        float dx = s.getX() + s.getWidth() / 2f - (phone.getX() + phone.getWidth() / 2f);
        float dy = s.getY() + s.getHeight() / 2f - (phone.getY() + phone.getHeight() / 2f);
        phone.animate().translationXBy(dx).translationYBy(dy).scaleX(1f).scaleY(1f).setDuration(160).start();
        s.setScaleX(1f);
        s.setScaleY(1f);

        VibratorManager vibrators = getContext().getSystemService(VibratorManager.class);
        if (vibrators != null && vibrators.getDefaultVibrator().hasVibrator()) {
            vibrators.getDefaultVibrator().vibrate(VibrationEffect.createOneShot(60, VibrationEffect.DEFAULT_AMPLITUDE));
        }
        b.nfcRing.setAlpha(.9f);
        b.nfcRing.setScaleX(1f);
        b.nfcRing.setScaleY(1f);
        b.nfcRing.animate().alpha(0f).scaleX(1.9f).scaleY(1.9f).setDuration(520).start();
        b.dragHint.setText(R.string.tut_drag_ok);
        Step expected = step;
        handler.postDelayed(() -> {
            if (expected != null) Tutorial.openTag(activity, expected);
        }, 700);
    }
}
