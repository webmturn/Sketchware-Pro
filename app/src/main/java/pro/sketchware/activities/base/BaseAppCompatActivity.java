package pro.sketchware.activities.base;

import android.Manifest;
import android.content.DialogInterface.OnCancelListener;
import android.content.pm.PackageManager;
import android.content.res.Resources;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.widget.Toast;
import androidx.activity.EdgeToEdge;
import androidx.activity.SystemBarStyle;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.view.WindowInsetsCompat;
import com.google.firebase.analytics.FirebaseAnalytics;
import pro.sketchware.R;
import pro.sketchware.util.SketchToast;
import pro.sketchware.util.UI;
import pro.sketchware.util.locale.LanguageOverrideManager;
import pro.sketchware.util.locale.LanguageOverrideResources;
import pro.sketchware.widgets.LoadingDialog;
import pro.sketchware.widgets.ProgressDialog;

public abstract class BaseAppCompatActivity extends AppCompatActivity {

    public FirebaseAnalytics mAnalytics;

    protected ProgressDialog progressDialog;
    private LoadingDialog lottieDialog;
    private LanguageOverrideResources translatedResources;
    private long translationRevision;

    @Override
    public Resources getResources() {
        Resources resources = super.getResources();
        if (LanguageOverrideManager.getInstance().getActivePack(resources) == null)
            return resources;
        if (translatedResources == null || !translatedResources.wraps(resources)) {
            translatedResources = new LanguageOverrideResources(resources);
        }
        return translatedResources;
    }

    public void showProgressDialogWithCancel(OnCancelListener cancelListener) {
        if (progressDialog != null && !progressDialog.isShowing()) {
            progressDialog.setOnCancelListener(cancelListener);
            progressDialog.show();
        }
    }

    public void setProgressMessage(String message) {
        if (progressDialog != null && progressDialog.isShowing()) {
            progressDialog.setMessage(message);
        }
    }

    protected void showLoadingError(Throwable error) {
        String message = getString(R.string.common_error_an_error_occurred);
        String detail = error.getMessage();
        if (detail != null && !detail.isEmpty()) message += "[" + detail + "]";
        showLoadingError(message);
    }

    protected void showLoadingError(String message) {
        dismissLoadingDialog();
        if (message == null || message.isEmpty()) {
            message = getString(R.string.common_error_an_error_occurred);
        }
        SketchToast.warning(this, message, Toast.LENGTH_LONG).show();
    }

    public void dismissLoadingDialog() {
        try {
            if (lottieDialog != null && lottieDialog.isShowing()) {
                lottieDialog.dismiss();
            }
        } catch (Exception e) {
            lottieDialog = null;
            lottieDialog = new LoadingDialog(this);
        }
    }

    public void dismissProgressDialog() {
        try {
            if (progressDialog != null && progressDialog.isShowing()) {
                progressDialog.dismiss();
            }
        } catch (Exception e) {
            progressDialog = null;
            progressDialog = new ProgressDialog(this);
        }
    }

    public boolean isStoragePermissionGranted() {
        return ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE)
                        == PackageManager.PERMISSION_GRANTED
                && ContextCompat.checkSelfPermission(
                                this, Manifest.permission.READ_EXTERNAL_STORAGE)
                        == PackageManager.PERMISSION_GRANTED;
    }

    public void showLoadingDialog() {
        if (lottieDialog != null && !lottieDialog.isShowing() && !isFinishing()) {
            lottieDialog.show();
        }
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        translationRevision = LanguageOverrideManager.getInstance().getRevision();
        lottieDialog = new LoadingDialog(this);
        progressDialog = new ProgressDialog(this);
        mAnalytics = null;
    }

    @Override
    public void onDestroy() {
        if (lottieDialog != null && lottieDialog.isShowing()) {
            lottieDialog.cancelAnimation();
        }
        super.onDestroy();
    }

    @Override
    public void onPause() {
        if (lottieDialog != null && lottieDialog.isShowing()) {
            lottieDialog.pauseAnimation();
        }
        super.onPause();
    }

    @Override
    public void onResume() {
        super.onResume();
        long revision = LanguageOverrideManager.getInstance().getRevision();
        if (translationRevision != revision && !isFinishing()) {
            translationRevision = revision;
            recreate();
            return;
        }
        if (lottieDialog != null && lottieDialog.isShowing()) {
            lottieDialog.resumeAnimation();
        }
    }

    public void handleInsets(View root) {
        UI.addWindowInsetToPadding(
                root, WindowInsetsCompat.Type.navigationBars(), false, false, false, true);
    }

    protected void enableEdgeToEdgeNoContrast() {
        SystemBarStyle systemBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT);
        EdgeToEdge.enable(this, systemBarStyle);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            getWindow().setNavigationBarContrastEnforced(false);
        }
    }
}
