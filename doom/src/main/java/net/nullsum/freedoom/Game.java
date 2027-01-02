package net.nullsum.freedoom;

import android.app.Activity;
import android.content.Context;
import android.graphics.PixelFormat;
import android.media.AudioTrack;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Message;
import android.util.Log;
import android.view.KeyCharacterMap;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.BaseInputConnection;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputMethodManager;

import com.beloko.libsdl.SDLLib;
import com.beloko.touchcontrols.ControlInterpreter;
import com.beloko.touchcontrols.ShowKeyboard;
import com.beloko.touchcontrols.TouchControlsEditing;
import com.beloko.touchcontrols.TouchControlsSettings;
import com.beloko.touchcontrols.TouchSettings;

import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.opengles.GL10;

public class Game extends Activity implements Handler.Callback {

    String LOG = "Game";

    Activity act;
    int surfaceWidth = -1, surfaceHeight;
    int resDiv = 1;
    private ControlInterpreter controlInterp;
    private String args;
    private String gamePath;
    private boolean setupLaunch;
    private GameView mGLSurfaceView = null;
    private QuakeRenderer mRenderer = new QuakeRenderer();
    private Handler handlerUI;

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        act = this;
        handlerUI = new Handler(this);

        AppSettings.reloadSettings(getApplication());

        args = getIntent().getStringExtra("args");
        gamePath = getIntent().getStringExtra("game_path");
        setupLaunch = getIntent().getBooleanExtra("setup_launch", false);
        resDiv = getIntent().getIntExtra("res_div", 1);

        requestWindowFeature(Window.FEATURE_NO_TITLE);
        getWindow().setFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN,
                WindowManager.LayoutParams.FLAG_FULLSCREEN);
        getWindow().setFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
                WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        Utils.setImmersionMode(this);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT,
                this::sendEscapeToEngine);
        }

        start_game();
    }

    public void forceShowKeyboard() {
        runOnUiThread(() -> {
            if (mGLSurfaceView == null) return;
            mGLSurfaceView.setFocusable(true);
            mGLSurfaceView.setFocusableInTouchMode(true);
            mGLSurfaceView.requestFocus();
            mGLSurfaceView.postDelayed(() -> {
                InputMethodManager imm =
                    (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
                if (imm != null) {
                    imm.showSoftInput(mGLSurfaceView, InputMethodManager.SHOW_IMPLICIT);
                }
            }, 80);
        });
    }

    private void sendEscapeToEngine() {
        if (controlInterp != null) {
            controlInterp.onKeyDown(KeyEvent.KEYCODE_ESCAPE, new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ESCAPE));
            controlInterp.onKeyUp(KeyEvent.KEYCODE_ESCAPE, new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ESCAPE));
        }
    }

    private void sendTextToEngine(CharSequence text) {
        if (controlInterp == null || text == null) return;
        KeyCharacterMap kcm = KeyCharacterMap.load(KeyCharacterMap.VIRTUAL_KEYBOARD);
        KeyEvent[] events = kcm.getEvents(text.toString().toCharArray());
        if (events != null) {
            for (KeyEvent ev : events) {
                if (ev.getAction() == KeyEvent.ACTION_DOWN) {
                    controlInterp.onKeyDown(ev.getKeyCode(), ev);
                } else if (ev.getAction() == KeyEvent.ACTION_UP) {
                    controlInterp.onKeyUp(ev.getKeyCode(), ev);
                }
            }
        }
    }

    @Override
    public void onBackPressed() {
        sendEscapeToEngine();
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (event.getKeyCode() == KeyEvent.KEYCODE_BACK) {
            if (controlInterp != null) {
                if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
                    controlInterp.onKeyDown(KeyEvent.KEYCODE_ESCAPE, new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ESCAPE));
                } else if (event.getAction() == KeyEvent.ACTION_UP) {
                    controlInterp.onKeyUp(KeyEvent.KEYCODE_ESCAPE, new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ESCAPE));
                }
            }
            return true;
        }
        if (event.getKeyCode() == KeyEvent.KEYCODE_VOLUME_UP) {
            if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
                forceShowKeyboard();
            }
            return true;
        }
        if (event.getAction() == KeyEvent.ACTION_MULTIPLE
                && event.getKeyCode() == KeyEvent.KEYCODE_UNKNOWN
                && event.getCharacters() != null) {
            sendTextToEngine(event.getCharacters());
            return true;
        }
        return super.dispatchKeyEvent(event);
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        Utils.onWindowFocusChanged(this, hasFocus);
        if (hasFocus && mGLSurfaceView != null) {
            mGLSurfaceView.setFocusable(true);
            mGLSurfaceView.setFocusableInTouchMode(true);
            mGLSurfaceView.requestFocus();
        }
    }

    public void start_game() {
        NativeLib.loadLibraries();
        NativeLib engine = new NativeLib();

        controlInterp = new ControlInterpreter(engine, Utils.getGameGamepadConfig(this.getResources()), TouchSettings.gamePadControlsFile, TouchSettings.gamePadEnabled);

        TouchControlsSettings.setup(act, engine);
        TouchControlsSettings.loadSettings(act);
        TouchControlsSettings.sendToQuake();

        TouchControlsEditing.setup(act);

        mGLSurfaceView = new GameView(this);
        NativeLib.gv = mGLSurfaceView;
        ShowKeyboard.setup(act, mGLSurfaceView);

        mGLSurfaceView.setEGLConfigChooser(new BestEglChooser(getApplicationContext()));
        mGLSurfaceView.setRenderer(mRenderer);
        mGLSurfaceView.setKeepScreenOn(true);

        setContentView(mGLSurfaceView);
        mGLSurfaceView.setFocusable(true);
        mGLSurfaceView.setFocusableInTouchMode(true);
        mGLSurfaceView.requestFocus();
    }

    @Override
    protected void onPause() {
        Log.i(LOG, "onPause");
        SDLLib.nativePause();
        SDLLib.onPause();
        super.onPause();
    }

    @Override
    protected void onResume() {
        Log.i(LOG, "onResume");
        SDLLib.nativeResume();
        SDLLib.onResume();
        super.onResume();
        mGLSurfaceView.onResume();
    }

    @Override
    protected void onDestroy() {
        Log.i(LOG, "onDestroy");
        super.onDestroy();
        System.exit(0);
    }

    @Override
    public boolean handleMessage(Message msg) {
        return false;
    }

    class GameView extends MyGLSurfaceView {
        public GameView(Context context) {
            super(context);
        }

        @Override
        public boolean onCheckIsTextEditor() {
            return true;
        }

        @Override
        public InputConnection onCreateInputConnection(EditorInfo outAttrs) {
            outAttrs.inputType = EditorInfo.TYPE_CLASS_TEXT | EditorInfo.TYPE_TEXT_FLAG_NO_SUGGESTIONS;
            outAttrs.imeOptions = EditorInfo.IME_FLAG_NO_FULLSCREEN | EditorInfo.IME_ACTION_DONE;
            return new BaseInputConnection(this, false) {
                @Override
                public boolean commitText(CharSequence text, int newCursorPosition) {
                    sendTextToEngine(text);
                    return true;
                }

                @Override
                public boolean deleteSurroundingText(int beforeLength, int afterLength) {
                    for (int i = 0; i < beforeLength; i++) {
                        sendKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DEL));
                        sendKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DEL));
                    }
                    return true;
                }

                @Override
                public boolean performEditorAction(int actionCode) {
                    if (actionCode == EditorInfo.IME_ACTION_DONE) {
                        sendKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER));
                        sendKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER));
                        return true;
                    }
                    return super.performEditorAction(actionCode);
                }

                @Override
                public boolean sendKeyEvent(KeyEvent event) {
                    if (event.getAction() == KeyEvent.ACTION_DOWN) {
                        return controlInterp.onKeyDown(event.getKeyCode(), event);
                    } else if (event.getAction() == KeyEvent.ACTION_UP) {
                        return controlInterp.onKeyUp(event.getKeyCode(), event);
                    }
                    return super.sendKeyEvent(event);
                }
            };
        }

        @Override
        public boolean onGenericMotionEvent(MotionEvent event) {
            return controlInterp.onGenericMotionEvent(event);
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            return controlInterp.onTouchEvent(event);
        }

        @Override
        public boolean onKeyDown(int keyCode, KeyEvent event) {
            return controlInterp.onKeyDown(keyCode, event);
        }

        @Override
        public boolean onKeyUp(int keyCode, KeyEvent event) {
            return controlInterp.onKeyUp(keyCode, event);
        }
    }

    class QuakeRenderer implements MyGLSurfaceView.Renderer {
        boolean divDone = false;
        int notifiedflags;
        boolean SDLinited = false;

        public void onSurfaceCreated(GL10 gl, EGLConfig config) {
            Log.d("Renderer", "onSurfaceCreated");
        }

        private void init(int width, int height) {
            Log.i(LOG, "screen size : " + width + "x" + height);
            NativeLib.setScreenSize(width, height);
            Utils.copyPNGAssets(getApplicationContext(), AppSettings.graphicsDir);

            Log.i(LOG, "Quake2Init start");
            String gzdoom_args = "-width " + surfaceWidth / resDiv + " -height " + surfaceHeight / resDiv + " +set vid_renderer 1 ";
            String[] args_array = Utils.createArgs(args + gzdoom_args);

            int audioSample = AudioTrack.getNativeOutputSampleRate(AudioTrack.MODE_STREAM);
            Log.d(LOG, "audioSample = " + audioSample);
            if ((audioSample != 48000) && (audioSample != 44100))
                audioSample = 48000;

            int ret = NativeLib.init(AppSettings.graphicsDir, audioSample, args_array, 0, gamePath);
            Log.i(LOG, "Quake2Init done");
        }

        public void onDrawFrame(GL10 gl) {
            if (!divDone) {
                handlerUI.post(() -> {
                    mGLSurfaceView.getHolder().setFixedSize(surfaceWidth / resDiv, surfaceHeight / resDiv);
                    divDone = true;
                });
            }

            if (divDone) {
                init(surfaceWidth / resDiv, surfaceHeight / resDiv);
            } else {
                try {
                    Thread.sleep(200);
                } catch (InterruptedException e) {
                    e.printStackTrace();
                }
            }
        }

        public void onSurfaceChanged(GL10 gl, int width, int height) {
            Log.d("Renderer", String.format("onSurfaceChanged %dx%d", width, height));
            if (surfaceWidth == -1) {
                surfaceWidth = width;
                surfaceHeight = height;
            }

            if (!SDLinited) {
                SDLLib.nativeInit(false);
                SDLLib.surfaceChanged(PixelFormat.RGBA_8888, surfaceWidth / resDiv, surfaceHeight / resDiv);
                SDLinited = true;
            }

            controlInterp.setScreenSize(surfaceWidth, surfaceHeight);
        }
    }
}
