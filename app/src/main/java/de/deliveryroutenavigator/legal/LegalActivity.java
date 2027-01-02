package de.deliveryroutenavigator.legal;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;

import androidx.activity.EdgeToEdge;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import de.deliveryroutenavigator.R;
import de.deliveryroutenavigator.databinding.ActivityLegalBinding;

public class LegalActivity extends AppCompatActivity {

    private ActivityLegalBinding binding;

    public static void start(@NonNull final Context context) {
        context.startActivity(new Intent(context, LegalActivity.class));
    }

    @Override
    protected void onCreate(@Nullable final Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        binding = ActivityLegalBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        applyInsets();
        setupToolbar();

        binding.btnOpenOsmCopyright.setOnClickListener(
                view -> LegalLinks.openUrl(this, LegalLinks.OSM_COPYRIGHT_URL));
        binding.btnOpenOdbl.setOnClickListener(
                view -> LegalLinks.openUrl(this, LegalLinks.ODBL_LICENSE_URL));
        binding.itemImpressum.setOnClickListener(
                view -> LegalLinks.openUrl(this, LegalLinks.IMPRESSUM_URL));
        binding.itemPrivacyPolicy.setOnClickListener(
                view -> LegalLinks.openUrl(this, LegalLinks.PRIVACY_POLICY_URL));
        binding.btnOpenGplLicense.setOnClickListener(
                view -> LegalLinks.openUrl(this, LegalLinks.GPL_3_LICENSE_URL));
        binding.btnOpenSourceCode.setOnClickListener(
                view -> LegalLinks.openUrl(this, LegalLinks.SOURCE_CODE_URL));
        binding.btnOpenOrganicMaps.setOnClickListener(
                view -> LegalLinks.openUrl(this, LegalLinks.ORGANIC_MAPS_URL));
        binding.btnOpenJsprit.setOnClickListener(
                view -> LegalLinks.openUrl(this, LegalLinks.JSPRIT_URL));
        binding.btnOpenApacheLicense.setOnClickListener(
                view -> LegalLinks.openUrl(this, LegalLinks.APACHE_2_LICENSE_URL));
    }

    private void applyInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.legalRoot, (view, insets) -> {
            final Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            binding.appBar.setPadding(0, systemBars.top, 0, 0);
            view.setPadding(systemBars.left, 0, systemBars.right, systemBars.bottom);
            return insets.inset(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
        });
        ViewCompat.requestApplyInsets(binding.legalRoot);
    }

    private void setupToolbar() {
        binding.toolbar.setNavigationIcon(R.drawable.ic_arrow_back);
        binding.toolbar.setNavigationOnClickListener(view -> getOnBackPressedDispatcher().onBackPressed());
    }
}
