package com.abouayoub.publisher;

import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.AutoCompleteTextView;
import android.widget.Button;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.android.material.card.MaterialCardView;
import com.google.android.material.textfield.TextInputEditText;

import java.util.concurrent.Executors;

public class MainActivity extends AppCompatActivity {
    private static final String[] CATEGORY_PRESETS = new String[]{
            "إسلامي / قرآني",
            "إسلامي / تعليمي",
            "تعليمي",
            "أدوات",
            "عام"
    };

    private TokenStore tokenStore;
    private MaterialCardView cardTokenBanner;
    private LinearLayout layoutApkPreview;
    private ImageView imgPreviewIcon;
    private TextView txtApkPackage;
    private TextView txtApkVersion;
    private TextInputEditText edtName;
    private TextInputEditText edtId;
    private AutoCompleteTextView edtCategory;
    private TextInputEditText edtDescription;
    private TextInputEditText edtTag;
    private MaterialCardView cardProgress;
    private TextView txtStatus;
    private ProgressBar progressUpload;
    private Button btnPublish;
    private Button btnPickApk;

    private ApkReader.ApkMetadata selectedApk;
    private Bitmap selectedIconBitmap;
    private boolean isPublishing = false;

    private final ActivityResultLauncher<String[]> apkPickerLauncher =
            registerForActivityResult(new ActivityResultContracts.OpenDocument(), uri -> {
                if (uri != null) {
                    handlePickedApk(uri);
                }
            });

    private final ActivityResultLauncher<String[]> iconPickerLauncher =
            registerForActivityResult(new ActivityResultContracts.OpenDocument(), uri -> {
                if (uri != null) {
                    handlePickedIcon(uri);
                }
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        tokenStore = new TokenStore(this);

        View headerBar = findViewById(R.id.headerBar);
        int baseTop = headerBar.getPaddingTop();
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.rootContainer), (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            headerBar.setPadding(
                    headerBar.getPaddingLeft(),
                    baseTop + bars.top,
                    headerBar.getPaddingRight(),
                    headerBar.getPaddingBottom()
            );
            v.setPadding(bars.left, 0, bars.right, bars.bottom);
            return insets;
        });

        cardTokenBanner = findViewById(R.id.cardTokenBanner);
        layoutApkPreview = findViewById(R.id.layoutApkPreview);
        imgPreviewIcon = findViewById(R.id.imgPreviewIcon);
        txtApkPackage = findViewById(R.id.txtApkPackage);
        txtApkVersion = findViewById(R.id.txtApkVersion);
        edtName = findViewById(R.id.edtName);
        edtId = findViewById(R.id.edtId);
        edtCategory = findViewById(R.id.edtCategory);
        edtDescription = findViewById(R.id.edtDescription);
        edtTag = findViewById(R.id.edtTag);
        cardProgress = findViewById(R.id.cardProgress);
        txtStatus = findViewById(R.id.txtStatus);
        progressUpload = findViewById(R.id.progressUpload);
        btnPublish = findViewById(R.id.btnPublish);
        btnPickApk = findViewById(R.id.btnPickApk);

        ArrayAdapter<String> catAdapter = new ArrayAdapter<>(this, android.R.layout.simple_dropdown_item_1line, CATEGORY_PRESETS);
        edtCategory.setAdapter(catAdapter);

        ImageButton btnSettings = findViewById(R.id.btnSettings);
        btnSettings.setOnClickListener(v -> showSettingsDialog());
        cardTokenBanner.setOnClickListener(v -> showSettingsDialog());

        btnPickApk.setOnClickListener(v -> apkPickerLauncher.launch(new String[]{
                "application/vnd.android.package-archive",
                "application/octet-stream",
                "*/*"
        }));

        findViewById(R.id.btnChangeIcon).setOnClickListener(v ->
                iconPickerLauncher.launch(new String[]{"image/*"}));

        btnPublish.setOnClickListener(v -> startPublish());

        findViewById(R.id.btnViewPublished).setOnClickListener(v -> {
            if (!tokenStore.hasToken()) {
                Toast.makeText(this, "أدخل رمز GitHub Token أولاً من الإعدادات", Toast.LENGTH_SHORT).show();
                showSettingsDialog();
                return;
            }
            startActivity(new Intent(this, PublishedAppsActivity.class));
        });

        refreshTokenBanner();
    }

    private void refreshTokenBanner() {
        cardTokenBanner.setVisibility(tokenStore.hasToken() ? View.GONE : View.VISIBLE);
    }

    private void handlePickedApk(Uri uri) {
        btnPickApk.setEnabled(false);
        btnPickApk.setText("جاري قراءة ملف APK…");
        Executors.newSingleThreadExecutor().execute(() -> {
            try {
                ApkReader.ApkMetadata meta = ApkReader.readApk(this, uri);
                runOnUiThread(() -> {
                    btnPickApk.setEnabled(true);
                    btnPickApk.setText("اختيار ملف APK آخر");
                    selectedApk = meta;
                    selectedIconBitmap = meta.iconBitmap;

                    layoutApkPreview.setVisibility(View.VISIBLE);
                    if (selectedIconBitmap != null) {
                        imgPreviewIcon.setImageBitmap(selectedIconBitmap);
                    } else {
                        imgPreviewIcon.setImageResource(R.mipmap.ic_launcher);
                    }
                    txtApkPackage.setText(meta.packageName);
                    txtApkVersion.setText("الإصدار " + meta.versionName + " (كود " + meta.versionCode + ") • " + meta.sizeFormatted);

                    edtName.setText(meta.appName);
                    edtId.setText(meta.suggestedId);
                    edtTag.setText(meta.suggestedTag);
                    if (getText(edtDescription).isEmpty()) {
                        edtDescription.setText("الإصدار " + meta.versionName + " من تطبيق " + meta.appName + ".");
                    }
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    btnPickApk.setEnabled(true);
                    btnPickApk.setText(R.string.pick_apk);
                    Toast.makeText(this, "خطأ: " + e.getMessage(), Toast.LENGTH_LONG).show();
                });
            }
        });
    }

    private void handlePickedIcon(Uri uri) {
        Executors.newSingleThreadExecutor().execute(() -> {
            try {
                Bitmap bitmap = ApkReader.decodeCustomIcon(this, uri);
                runOnUiThread(() -> {
                    selectedIconBitmap = bitmap;
                    imgPreviewIcon.setImageBitmap(bitmap);
                    Toast.makeText(this, "تم تحديث الأيقونة المختارة", Toast.LENGTH_SHORT).show();
                });
            } catch (Exception e) {
                runOnUiThread(() ->
                        Toast.makeText(this, "تعذر قراءة الصورة: " + e.getMessage(), Toast.LENGTH_LONG).show());
            }
        });
    }

    private void startPublish() {
        if (isPublishing) {
            return;
        }
        if (!tokenStore.hasToken()) {
            Toast.makeText(this, "أدخل رمز GitHub Token أولاً من الإعدادات", Toast.LENGTH_SHORT).show();
            showSettingsDialog();
            return;
        }
        if (selectedApk == null || !selectedApk.apkFile.exists()) {
            Toast.makeText(this, "اختر ملف APK أولاً", Toast.LENGTH_SHORT).show();
            return;
        }

        String name = getText(edtName);
        String id = ApkReader.sanitizeId(getText(edtId));
        String category = edtCategory.getText() == null ? "" : edtCategory.getText().toString().trim();
        String description = getText(edtDescription);
        String tag = getText(edtTag).replaceAll("\\s+", "-");

        if (name.isEmpty()) {
            Toast.makeText(this, "اكتب اسم التطبيق", Toast.LENGTH_SHORT).show();
            return;
        }
        if (tag.isEmpty()) {
            tag = id + "-v" + selectedApk.versionName.replaceAll("[^a-zA-Z0-9._-]", "_");
        }
        if (category.isEmpty()) {
            category = "عام";
        }
        edtId.setText(id);
        edtTag.setText(tag);

        GitHubPublisher.PublishRequest req = new GitHubPublisher.PublishRequest();
        req.owner = tokenStore.getOwner();
        req.repo = tokenStore.getRepo();
        req.token = tokenStore.getToken();
        req.id = id;
        req.name = name;
        req.packageName = selectedApk.packageName;
        req.versionName = selectedApk.versionName;
        req.versionCode = selectedApk.versionCode;
        req.size = selectedApk.sizeFormatted;
        req.category = category;
        req.description = description;
        req.tag = tag;
        req.apkFile = selectedApk.apkFile;
        req.iconPngBytes = selectedIconBitmap != null ? ApkReader.bitmapToPngBytes(selectedIconBitmap) : null;

        isPublishing = true;
        btnPublish.setEnabled(false);
        btnPickApk.setEnabled(false);
        cardProgress.setVisibility(View.VISIBLE);
        txtStatus.setText("جاري بدء النشر…");
        progressUpload.setProgress(0);

        GitHubPublisher.publishApp(req, new GitHubPublisher.PublishListener() {
            @Override
            public void onStep(String message, int progressPercent) {
                txtStatus.setText(message);
                progressUpload.setProgress(progressPercent);
            }

            @Override
            public void onSuccess(String releaseUrl, String appName) {
                isPublishing = false;
                btnPublish.setEnabled(true);
                btnPickApk.setEnabled(true);
                new AlertDialog.Builder(MainActivity.this)
                        .setTitle("تم نشر التطبيق بنجاح")
                        .setMessage("تم رفع «" + appName + "» مع أيقونته وتحديث apps.json تلقائياً.\n\nسيظهر الآن داخل متجر أبو أيوب (اسحب الشاشة للأسفل للتحديث الفوري).")
                        .setPositiveButton("حسناً", null)
                        .setNeutralButton("فتح الإصدار", (d, w) -> {
                            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(releaseUrl));
                            startActivity(i);
                        })
                        .show();
            }

            @Override
            public void onError(String error) {
                isPublishing = false;
                btnPublish.setEnabled(true);
                btnPickApk.setEnabled(true);
                txtStatus.setText("فشل النشر: " + error);
                new AlertDialog.Builder(MainActivity.this)
                        .setTitle("تعذر النشر")
                        .setMessage(error)
                        .setPositiveButton("حسناً", null)
                        .show();
            }
        });
    }

    private void showSettingsDialog() {
        View view = LayoutInflater.from(this).inflate(R.layout.dialog_github_settings, null);
        TextInputEditText edtOwner = view.findViewById(R.id.edtOwner);
        TextInputEditText edtRepo = view.findViewById(R.id.edtRepo);
        TextInputEditText edtToken = view.findViewById(R.id.edtToken);

        edtOwner.setText(tokenStore.getOwner());
        edtRepo.setText(tokenStore.getRepo());
        edtToken.setText(tokenStore.getToken());

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(R.string.settings_title)
                .setView(view)
                .setPositiveButton(R.string.save, null)
                .setNeutralButton(R.string.test_connection, null)
                .setNegativeButton(R.string.cancel, null)
                .create();

        dialog.setOnShowListener(d -> {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                String owner = getText(edtOwner);
                String repo = getText(edtRepo);
                String token = getText(edtToken);
                if (owner.isEmpty() || repo.isEmpty()) {
                    Toast.makeText(this, "أدخل اسم المستخدم والمستودع", Toast.LENGTH_SHORT).show();
                    return;
                }
                try {
                    tokenStore.save(owner, repo, token);
                    refreshTokenBanner();
                    Toast.makeText(this, "تم حفظ الإعدادات بشكل مشفّر", Toast.LENGTH_SHORT).show();
                    dialog.dismiss();
                } catch (Exception e) {
                    Toast.makeText(this, "تعذر حفظ الرمز: " + e.getMessage(), Toast.LENGTH_LONG).show();
                }
            });

            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> {
                String owner = getText(edtOwner);
                String repo = getText(edtRepo);
                String token = getText(edtToken);
                if (owner.isEmpty() || repo.isEmpty() || token.isEmpty()) {
                    Toast.makeText(this, "أدخل جميع الحقول لاختبار الاتصال", Toast.LENGTH_SHORT).show();
                    return;
                }
                Toast.makeText(this, "جاري اختبار الاتصال…", Toast.LENGTH_SHORT).show();
                GitHubPublisher.testConnection(owner, repo, token, new GitHubPublisher.SimpleCallback() {
                    @Override
                    public void onSuccess(String message) {
                        Toast.makeText(MainActivity.this, message, Toast.LENGTH_LONG).show();
                    }

                    @Override
                    public void onError(String error) {
                        Toast.makeText(MainActivity.this, error, Toast.LENGTH_LONG).show();
                    }
                });
            });
        });

        dialog.show();
    }

    private String getText(TextInputEditText editText) {
        return editText.getText() == null ? "" : editText.getText().toString().trim();
    }
}
