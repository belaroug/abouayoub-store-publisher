package com.abouayoub.publisher;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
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
            holder.txtPkg.setText(app.packageName);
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
            final Button btnDelete;

            VH(@NonNull View itemView) {
                super(itemView);
                txtName = itemView.findViewById(R.id.txtPubName);
                txtMeta = itemView.findViewById(R.id.txtPubMeta);
                txtPkg = itemView.findViewById(R.id.txtPubPkg);
                btnDelete = itemView.findViewById(R.id.btnDeletePub);
            }
        }
    }
}
