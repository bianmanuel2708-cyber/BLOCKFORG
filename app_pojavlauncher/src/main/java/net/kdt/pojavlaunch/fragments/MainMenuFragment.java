package net.kdt.pojavlaunch.fragments;

import static net.kdt.pojavlaunch.Tools.hasNoOnlineProfileDialog;
import static net.kdt.pojavlaunch.Tools.hasOnlineProfile;
import static net.kdt.pojavlaunch.Tools.openPath;

import android.annotation.SuppressLint;
import android.os.Bundle;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.kdt.mcgui.mcVersionSpinner;

import net.kdt.pojavlaunch.R;
import net.kdt.pojavlaunch.Tools;
import net.kdt.pojavlaunch.extra.ExtraConstants;
import net.kdt.pojavlaunch.extra.ExtraCore;
import net.kdt.pojavlaunch.prefs.LauncherPreferences;
import net.kdt.pojavlaunch.value.launcherprofiles.LauncherProfiles;
import net.kdt.pojavlaunch.value.launcherprofiles.MinecraftProfile;

import java.io.File;

public class MainMenuFragment extends Fragment {
    public static final String TAG = "MainMenuFragment";
    private mcVersionSpinner mVersionSpinner;

    public MainMenuFragment() { super(); }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        FrameLayout root = new FrameLayout(requireContext());
        View nativeControls = inflater.inflate(R.layout.fragment_launcher, root, false);
        nativeControls.setVisibility(View.INVISIBLE);
        root.addView(nativeControls, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        mVersionSpinner = nativeControls.findViewById(R.id.mc_version_spinner);

        WebView web = new WebView(requireContext());
        web.setBackgroundColor(android.graphics.Color.TRANSPARENT);
        WebSettings settings = web.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setAllowFileAccess(true);
        settings.setAllowContentAccess(false);
        settings.setSupportZoom(false);
        settings.setBuiltInZoomControls(false);
        settings.setDisplayZoomControls(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        web.setWebViewClient(new WebViewClient());
        web.setWebChromeClient(new WebChromeClient());
        web.addJavascriptInterface(new LauncherBridge(), "BlockForge");
        root.addView(web, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        web.loadUrl("file:///android_asset/blockforge/index.html");
        return root;
    }

    private class LauncherBridge {
        @JavascriptInterface public void play() {
            requireActivity().runOnUiThread(() -> {
                if (!hasOnlineProfile()) {
                    hasNoOnlineProfileDialog(requireActivity());
                    return;
                }
                ExtraCore.setValue(ExtraConstants.LAUNCH_GAME, true);
            });
        }

        @JavascriptInterface public void chooseVersion() {
            requireActivity().runOnUiThread(() -> {
                if (mVersionSpinner != null) mVersionSpinner.openProfileEditor(requireActivity());
            });
        }

        @JavascriptInterface public void microsoft() {
            requireActivity().runOnUiThread(() -> Tools.swapFragment(requireActivity(),
                    MicrosoftLoginFragment.class, MicrosoftLoginFragment.TAG, null));
        }

        @JavascriptInterface public void mods() {
            requireActivity().runOnUiThread(() -> {
                if (!hasOnlineProfile()) {
                    hasNoOnlineProfileDialog(requireActivity());
                    return;
                }
                Tools.installMod(requireActivity(), false);
            });
        }

        @JavascriptInterface public void resources() {
            requireActivity().runOnUiThread(() -> {
                File dir = new File(Tools.DIR_GAME_HOME, "resourcepacks");
                if (!dir.exists()) dir.mkdirs();
                openPath(requireActivity(), dir, false);
            });
        }

        @JavascriptInterface public void worlds() {
            requireActivity().runOnUiThread(() -> {
                File dir = new File(Tools.DIR_GAME_HOME, "saves");
                if (!dir.exists()) dir.mkdirs();
                openPath(requireActivity(), dir, false);
            });
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        if (mVersionSpinner != null) mVersionSpinner.reloadProfiles();
    }
}
