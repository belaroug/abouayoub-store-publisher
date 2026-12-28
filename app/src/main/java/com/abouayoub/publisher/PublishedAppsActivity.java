package com.abouayoub.publisher;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.textfield.TextInputEditText;

import java.util.List;

public class PublishedAppsActivity extends AppCompatActivity {
    private TokenStore tokenStore;
    private RecyclerView recyclerPublished;
    private ProgressBar progressPublished;
    private TextView txtEmptyPublished;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_published_apps);

        tokenStore = new TokenStore(this);

        View header = findViewById(R.id.headerPublished);
        int baseTop = header.getPaddingTop();
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.rootPublished), (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            header.setPadding(header.getPaddingLeft(), baseTop + bars.top, header.getPaddingRight(), header.getPaddingBottom());
            v.setPadding(bars.left, 0, bars.right, bars.bottom);
            return insets;
        });

        recyclerPublished = findViewById(R.id.recyclerPublished);
        progressPublished = findViewById(R.id.progressPublished);
        txtEmptyPublished = findViewById(R.id.txtEmptyPublished);
        recyclerPublished.setLayoutManager(new LinearLayoutManager(this));

        findViewById(R.id.btnBack).setOnClickListener(v -> finish());
        findViewById(R.id.btnSyncReleases).setOnClickListener(v -> syncReleases());
        findViewById(R.id.btnAddManual).setOnClickListener(v -> showEditDialog(null));
        findViewById(R.id.btnEditRawJson).setOnClickListener(v -> openRawJsonEditor());

        loadApps();
    }

    private void loadApps() {
        progressPublished.setVisibility(View.VISIBLE);
        txtEmptyPublished.setVisibility(View.GONE);
        GitHubPublisher.fetchPublishedApps(
                tokenStore.getOwner(),
                tokenStore.getRepo(),
                tokenStore.getToken(),
                new GitHubPublisher.AppsListCallback() {
                    @Override
                    public void onSuccess(List<GitHubPublisher.PublishedApp> apps) {
                        progressPublished.setVisibility(View.GONE);
                        if (apps.isEmpty()) {
                            txtEmptyPublished.setText(R.string.empty_published);
                            txtEmptyPublished.setVisibility(View.VISIBLE);
                            recyclerPublished.setAdapter(null);
                            return;
                        }
                        recyclerPublished.setAdapter(new PublishedAdapter(apps));
                    }

                    @Override
                    public void onError(String error) {
                        progressPublished.setVisibility(View.GONE);
                        txtEmptyPublished.setText("تعذر جلب القائمة: " + error);
                        txtEmptyPublished.setVisibility(View.VISIBLE);
                    }
                }
        );
    }

    private void syncReleases() {
        progressPublished.setVisibility(View.VISIBLE);
        Toast.makeText(this, "جاري فحص الإصدارات ومزامنة apps.json…", Toast.LENGTH_SHORT).show();
        GitHubPublisher.syncReleasesToCatalog(
                tokenStore.getOwner(),
                tokenStore.getRepo(),
                tokenStore.getToken(),
                new GitHubPublisher.SimpleCallback() {
                    @Override
                    public void onSuccess(String message) {
                        Toast.makeText(PublishedAppsActivity.this, message, Toast.LENGTH_LONG).show();
                        loadApps();
                    }

                    @Override
                    public void onError(String error) {
                        progressPublished.setVisibility(View.GONE);
                        Toast.makeText(PublishedAppsActivity.this, error, Toast.LENGTH_LONG).show();
                    }
                }
        );
    }

    private void showEditDialog(GitHubPublisher.PublishedApp existing) {
        View view = LayoutInflater.from(this).inflate(R.layout.dialog_edit_app, null);
        TextInputEditText edtName = view.findViewById(R.id.edtEditName);
        TextInputEditText edtId = view.findViewById(R.id.edtEditId);
        TextInputEditText edtPkg = view.findViewById(R.id.edtEditPackage);
        TextInputEditText edtVerName = view.findViewById(R.id.edtEditVersionName);
        TextInputEditText edtVerCode = view.findViewById(R.id.edtEditVersionCode);
        TextInputEditText edtSize = view.findViewById(R.id.edtEditSize);
        TextInputEditText edtCategory = view.findViewById(R.id.edtEditCategory);
        TextInputEditText edtDesc = view.findViewById(R.id.edtEditDesc);
        TextInputEditText edtIconUrl = view.findViewById(R.id.edtEditIconUrl);
        TextInputEditText edtApkUrl = view.findViewById(R.id.edtEditApkUrl);

        if (existing != null) {
            edtName.setText(existing.name);
            edtId.setText(existing.id);
            edtPkg.setText(existing.packageName);
            edtVerName.setText(existing.versionName);
            edtVerCode.setText(String.valueOf(existing.versionCode));
            edtSize.setText(existing.size);
            edtCategory.setText(existing.category);
            edtDesc.setText(existing.description);
            edtIconUrl.setText(existing.iconUrl);
            edtApkUrl.setText(existing.apkUrl);
        } else {
            edtVerName.setText("1.0.0");
            edtVerCode.setText("1");
            edtCategory.setText("إسلامي / قرآني");
            edtIconUrl.setText("https://raw.githubusercontent.com/" + tokenStore.getOwner() + "/" + tokenStore.getRepo() + "/main/icons/");
        }

        String title = existing == null ? "إضافة تطبيق إلى apps.json" : "تعديل بيانات التطبيق";
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(title)
                .setView(view)
                .setPositiveButton(R.string.save, null)
                .setNegativeButton(R.string.cancel, null)
                .create();

        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String name = val(edtName);
            String id = ApkReader.sanitizeId(val(edtId));
            String pkg = val(edtPkg);
            String verName = val(edtVerName);
            int verCode = 1;
            try {
                verCode = Math.max(1, Integer.parseInt(val(edtVerCode)));
            } catch (NumberFormatException ignored) { }
            String size = val(edtSize);
            String category = val(edtCategory);
            String desc = val(edtDesc);
            String iconUrl = val(edtIconUrl);
            String apkUrl = val(edtApkUrl);

            if (name.isEmpty() || apkUrl.isEmpty()) {
                Toast.makeText(this, "أدخل اسم التطبيق ورابط ملف APK على الأقل", Toast.LENGTH_SHORT).show();
                return;
            }

            GitHubPublisher.PublishedApp updated = new GitHubPublisher.PublishedApp(
                    id, name, pkg, verName, verCode, size, category, desc, iconUrl, apkUrl
            );
            String originalId = existing != null ? existing.id : null;
            progressPublished.setVisibility(View.VISIBLE);
            dialog.dismiss();
            GitHubPublisher.saveAppInCatalog(
                    tokenStore.getOwner(),
                    tokenStore.getRepo(),
                    tokenStore.getToken(),
                    updated,
                    originalId,
                    new GitHubPublisher.SimpleCallback() {
                        @Override
                        public void onSuccess(String message) {
                            Toast.makeText(PublishedAppsActivity.this, message, Toast.LENGTH_SHORT).show();
                            loadApps();
                        }

                        @Override
                        public void onError(String error) {
                            progressPublished.setVisibility(View.GONE);
                            Toast.makeText(PublishedAppsActivity.this, error, Toast.LENGTH_LONG).show();
                        }
                    }
            );
        }));
        dialog.show();
    }

    private void openRawJsonEditor() {
        progressPublished.setVisibility(View.VISIBLE);
        GitHubPublisher.fetchRawCatalogJson(
                tokenStore.getOwner(),
                tokenStore.getRepo(),
                tokenStore.getToken(),
                new GitHubPublisher.RawJsonCallback() {
                    @Override
                    public void onSuccess(String jsonContent) {
                        progressPublished.setVisibility(View.GONE);
                        View view = LayoutInflater.from(PublishedAppsActivity.this).inflate(R.layout.dialog_raw_json, null);
                        EditText edtRaw = view.findViewById(R.id.edtRawJson);
                        edtRaw.setText(jsonContent);

                        AlertDialog dialog = new AlertDialog.Builder(PublishedAppsActivity.this)
                                .setTitle("تحرير ملف apps.json")
                                .setView(view)
                                .setPositiveButton(R.string.save, null)
                                .setNegativeButton(R.string.cancel, null)
                                .create();

                        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                            String raw = edtRaw.getText() == null ? "" : edtRaw.getText().toString();
                            progressPublished.setVisibility(View.VISIBLE);
                            GitHubPublisher.saveRawCatalogJson(
                                    tokenStore.getOwner(),
                                    tokenStore.getRepo(),
                                    tokenStore.getToken(),
                                    raw,
                                    new GitHubPublisher.SimpleCallback() {
                                        @Override
                                        public void onSuccess(String message) {
                                            dialog.dismiss();
                                            Toast.makeText(PublishedAppsActivity.this, message, Toast.LENGTH_LONG).show();
                                            loadApps();
                                        }

                                        @Override
                                        public void onError(String error) {
                                            progressPublished.setVisibility(View.GONE);
                                            Toast.makeText(PublishedAppsActivity.this, error, Toast.LENGTH_LONG).show();
                                        }
                                    }
                            );
                        }));
                        dialog.show();
                    }

                    @Override
                    public void onError(String error) {
                        progressPublished.setVisibility(View.GONE);
                        Toast.makeText(PublishedAppsActivity.this, error, Toast.LENGTH_LONG).show();
                    }
                }
        );
    }

    private void confirmDelete(GitHubPublisher.PublishedApp app) {
        new AlertDialog.Builder(this)
                .setTitle("حذف من المتجر")
                .setMessage("هل تريد إزالة «" + app.name + "» من فهرس apps.json؟")
                .setPositiveButton(R.string.delete, (d, w) -> {
                    progressPublished.setVisibility(View.VISIBLE);
                    GitHubPublisher.deleteAppFromCatalog(
                            tokenStore.getOwner(),
                            tokenStore.getRepo(),
                            tokenStore.getToken(),
                            app.id,
                            new GitHubPublisher.SimpleCallback() {
                                @Override
                                public void onSuccess(String message) {
                                    Toast.makeText(PublishedAppsActivity.this, message, Toast.LENGTH_SHORT).show();
                                    loadApps();
                                }

                                @Override
                                public void onError(String error) {
                                    progressPublished.setVisibility(View.GONE);
                                    Toast.makeText(PublishedAppsActivity.this, error, Toast.LENGTH_LONG).show();
                                }
                            }
                    );
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private static String val(TextInputEditText et) {
        return et.getText() == null ? "" : et.getText().toString().trim();
    }

    private class PublishedAdapter extends RecyclerView.Adapter<PublishedAdapter.VH> {
        private final List<GitHubPublisher.PublishedApp> items;

        PublishedAdapter(List<GitHubPublisher.PublishedApp> items) {
            this.items = items;
        }

        @NonNull
        @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_published_app, parent, false);
            return new VH(v);
        }

        @Override
        public void onBindViewHolder(@NonNull VH holder, int position) {
            GitHubPublisher.PublishedApp app = items.get(position);
            holder.txtName.setText(app.name);
            holder.txtMeta.setText(app.category + " • الإصدار " + app.versionName + " • " + app.size);
            holder.txtPkg.setText(app.packageName == null || app.packageName.isEmpty() ? app.id : app.packageName);
            holder.btnEdit.setOnClickListener(v -> showEditDialog(app));
            holder.btnDelete.setOnClickListener(v -> confirmDelete(app));
        }

        @Override
        public int getItemCount() {
            return items.size();
        }

        class VH extends RecyclerView.ViewHolder {
            final TextView txtName;
            final TextView txtMeta;
            final TextView txtPkg;
            final Button btnEdit;
            final Button btnDelete;

            VH(@NonNull View itemView) {
                super(itemView);
                txtName = itemView.findViewById(R.id.txtPubName);
                txtMeta = itemView.findViewById(R.id.txtPubMeta);
                txtPkg = itemView.findViewById(R.id.txtPubPkg);
                btnEdit = itemView.findViewById(R.id.btnEditPub);
                btnDelete = itemView.findViewById(R.id.btnDeletePub);
            }
        }
    }
}
