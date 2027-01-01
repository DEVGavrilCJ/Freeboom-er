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
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.Window;
import android.view.WindowManager;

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

    private void sendEscapeToEngine() {
        if (controlInterp != null) {
            controlInterp.onKeyDown(KeyEvent.KEYCODE_ESCAPE, new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ESCAPE));
            controlInterp.onKeyUp(KeyEvent.KEYCODE_ESCAPE, new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ESCAPE));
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
        return super.dispatchKeyEvent(event);
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        Utils.onWindowFocusChanged(this, hasFocus);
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
        mGLSurfaceView.requestFocus();
        mGLSurfaceView.setFocusableInTouchMode(true);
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
