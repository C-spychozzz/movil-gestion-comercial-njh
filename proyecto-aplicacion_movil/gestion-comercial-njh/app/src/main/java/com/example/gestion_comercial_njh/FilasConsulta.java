package com.example.gestion_comercial_njh;

import android.view.LayoutInflater;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.RecyclerView;

import com.example.gestion_comercial_njh.databinding.RowMovementBinding;

import static com.example.gestion_comercial_njh.MainActivity.visible;

final class FilasConsulta extends ListAdapter<FilasConsulta.Fila, FilasConsulta.Soporte> {
    static final class Fila {
        final String clave, titulo, detalle;
        final boolean seccion;
        final Runnable abrir;

        Fila(String clave, String titulo, String detalle, boolean seccion, Runnable abrir) {
            this.clave = clave;
            this.titulo = titulo;
            this.detalle = detalle;
            this.seccion = seccion;
            this.abrir = abrir;
        }
    }

    private static final DiffUtil.ItemCallback<Fila> DIFERENCIAS = new DiffUtil.ItemCallback<>() {
        @Override public boolean areItemsTheSame(@NonNull Fila a, @NonNull Fila b) {
            return a.clave.equals(b.clave);
        }

        @Override public boolean areContentsTheSame(@NonNull Fila a, @NonNull Fila b) {
            return a.titulo.equals(b.titulo) && a.detalle.equals(b.detalle) && a.seccion == b.seccion
                    && (a.abrir == null) == (b.abrir == null);
        }
    };

    FilasConsulta() {
        super(DIFERENCIAS);
        setStateRestorationPolicy(StateRestorationPolicy.PREVENT_WHEN_EMPTY);
    }

    @NonNull @Override public Soporte onCreateViewHolder(@NonNull ViewGroup parent, int tipo) {
        var soporte = new Soporte(RowMovementBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false));
        soporte.itemView.setOnClickListener(v -> {
            int posicion = soporte.getBindingAdapterPosition();
            if (posicion == RecyclerView.NO_POSITION) return;
            Runnable abrir = getItem(posicion).abrir;
            if (abrir != null) abrir.run();
        });
        return soporte;
    }

    @Override public void onBindViewHolder(@NonNull Soporte soporte, int posicion) {
        var fila = getItem(posicion);
        var b = soporte.binding;
        b.section.setText(fila.titulo);
        b.summary.setText(fila.titulo);
        b.state.setText(fila.detalle);
        visible(b.section, fila.seccion);
        visible(b.summary, !fila.seccion);
        visible(b.state, !fila.detalle.isEmpty());
        soporte.itemView.setClickable(fila.abrir != null);
        soporte.itemView.setFocusable(fila.abrir != null);
    }

    static final class Soporte extends RecyclerView.ViewHolder {
        final RowMovementBinding binding;

        Soporte(RowMovementBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }
    }
}
