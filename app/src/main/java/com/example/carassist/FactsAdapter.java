package com.example.carassist;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import java.util.List;

public class FactsAdapter extends RecyclerView.Adapter<FactsAdapter.FactViewHolder> {

    private List<UserFact> facts;

    public FactsAdapter(List<UserFact> facts) {
        this.facts = facts;
    }

    @NonNull
    @Override
    public FactViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_fact, parent, false);
        return new FactViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull FactViewHolder holder, int position) {
        UserFact fact = facts.get(position);
        holder.bind(fact);
    }

    @Override
    public int getItemCount() {
        return facts.size();
    }

    public void updateFacts(List<UserFact> newFacts) {
        this.facts = newFacts;
        notifyDataSetChanged();
    }

    static class FactViewHolder extends RecyclerView.ViewHolder {
        private TextView factKeyText;
        private TextView factValueText;

        public FactViewHolder(@NonNull View itemView) {
            super(itemView);
            factKeyText = itemView.findViewById(R.id.factKeyText);
            factValueText = itemView.findViewById(R.id.factValueText);
        }

        public void bind(UserFact fact) {
            factKeyText.setText(capitalizeFirst(fact.getKey()) + ":");
            factValueText.setText(fact.getValue());
        }

        private String capitalizeFirst(String text) {
            if (text == null || text.isEmpty()) return text;
            return text.substring(0, 1).toUpperCase() + text.substring(1);
        }
    }
}