package com.libraryseat.app;

import android.content.Context;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.libraryseat.app.character.CharacterMood;
import com.libraryseat.app.character.Mascot;
import com.libraryseat.app.character.Scene;
import com.libraryseat.app.character.Speech;
import com.libraryseat.app.databinding.ActivityCharacterPreviewBinding;
import com.libraryseat.app.databinding.ItemCharacterPreviewBinding;

/**
 * 캐릭터 미리보기 (팀 확인용).
 * 모드를 고르면(수업 5.1 Spinner) 모든 상황(Scene)의 그림과 대사를 한 화면에 보여준다(수업 5.3 RecyclerView).
 * 실제로 그 상황을 만들지 않아도 새로 넣은 그림·대사가 어떻게 나오는지 바로 확인할 수 있다.
 * 줄마다 실제로 쓰인 리소스 이름(대사 배열, 그림 파일)도 함께 보여준다.
 */
public class CharacterPreviewActivity extends AppCompatActivity {

    private ActivityCharacterPreviewBinding binding;
    private final PreviewAdapter adapter = new PreviewAdapter();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WindowCompat.enableEdgeToEdge(getWindow());
        binding = ActivityCharacterPreviewBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        ViewCompat.setOnApplyWindowInsetsListener(binding.getRoot(), (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });
        setSupportActionBar(binding.toolbar);
        if (getSupportActionBar() != null) getSupportActionBar().setDisplayHomeAsUpEnabled(true);

        // 모드 선택 Spinner
        CharacterMood[] moods = CharacterMood.values();
        String[] names = new String[moods.length];
        for (int i = 0; i < moods.length; i++) names[i] = getString(moods[i].label);
        ArrayAdapter<String> spinnerAdapter =
                new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, names);
        spinnerAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        binding.spMood.setAdapter(spinnerAdapter);
        binding.spMood.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                adapter.setMood(moods[position]);
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });

        // 같은 상황의 다른 대사(무작위)를 보고 싶을 때
        binding.btnReroll.setOnClickListener(v -> adapter.notifyDataSetChanged());

        binding.rvPreview.setLayoutManager(new LinearLayoutManager(this));
        binding.rvPreview.setItemAnimator(null);
        binding.rvPreview.setAdapter(adapter);
    }

    @Override
    public boolean onSupportNavigateUp() {
        finish();
        return true;
    }

    /** 상황 하나 = 한 줄 */
    static class PreviewAdapter extends RecyclerView.Adapter<PreviewAdapter.Holder> {
        private final Scene[] scenes = Scene.values();
        private CharacterMood mood = CharacterMood.ANGEL;

        void setMood(CharacterMood mood) {
            if (this.mood == mood) return;
            this.mood = mood;
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new Holder(ItemCharacterPreviewBinding.inflate(
                    LayoutInflater.from(parent.getContext()), parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull Holder holder, int position) {
            holder.bind(scenes[position], mood);
        }

        @Override
        public int getItemCount() {
            return scenes.length;
        }

        static class Holder extends RecyclerView.ViewHolder {
            private final ItemCharacterPreviewBinding b;

            Holder(ItemCharacterPreviewBinding b) {
                super(b.getRoot());
                this.b = b;
            }

            void bind(Scene scene, CharacterMood mood) {
                Context ctx = b.getRoot().getContext();
                b.tvScene.setText(scene.label);

                String line = Mascot.line(ctx, mood, scene, scene.sampleArgs);
                Speech.replayNextLine(b.character.tvLine);
                Mascot.showLine(b.character, mood, scene,
                        line.isEmpty() ? ctx.getString(R.string.preview_missing) : line);
                b.tvSource.setText(ctx.getString(R.string.preview_source_format,
                        Mascot.linesName(ctx, mood, scene), Mascot.imageName(ctx, mood, scene)));
            }
        }
    }
}
