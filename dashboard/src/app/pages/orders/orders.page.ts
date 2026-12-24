import { DatePipe, DecimalPipe } from '@angular/common';
import { Component, OnInit, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatTableModule } from '@angular/material/table';
import { ApiService } from '../../core/api.service';
import { CATALOG, Order, Stock } from '../../core/models';

@Component({
  selector: 'app-orders-page',
  imports: [
    DatePipe,
    DecimalPipe,
    ReactiveFormsModule,
    RouterLink,
    MatButtonModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    MatTableModule,
  ],
  templateUrl: './orders.page.html',
  styleUrl: './orders.page.scss',
})
export class OrdersPage implements OnInit {
  private readonly api = inject(ApiService);
  private readonly fb = inject(FormBuilder);

  protected readonly catalog = CATALOG;
  protected readonly orders = signal<Order[]>([]);
  protected readonly stock = signal<Stock[]>([]);
  protected readonly error = signal('');
  protected readonly placing = signal(false);
  protected readonly columns = ['createdAt', 'id', 'status', 'totalAmount', 'open'];

  protected readonly form = this.fb.nonNullable.group({
    sku: ['SKU-WIDGET', Validators.required],
    quantity: [1, [Validators.required, Validators.min(1)]],
  });

  ngOnInit(): void {
    this.reload();
  }

  protected place(): void {
    if (this.form.invalid) {
      return;
    }
    const { sku, quantity } = this.form.getRawValue();
    const item = this.catalog.find((entry) => entry.sku === sku);
    if (!item) {
      return;
    }
    this.placing.set(true);
    this.error.set('');
    this.api.placeOrder(sku, quantity, item.unitPrice).subscribe({
      next: () => {
        this.placing.set(false);
        this.reload();
      },
      error: (err: { error?: { detail?: string }; message?: string }) => {
        this.placing.set(false);
        this.error.set(err.error?.detail ?? err.message ?? 'Could not place the order');
      },
    });
  }

  protected available(sku: string): number | null {
    return this.stock().find((item) => item.sku === sku)?.available ?? null;
  }

  private reload(): void {
    this.api.listOrders().subscribe({
      next: (page) => this.orders.set(page.content),
      error: () => this.error.set('Could not load orders'),
    });
    this.api.listStock().subscribe({
      next: (stock) => this.stock.set(stock),
      error: () => undefined,
    });
  }
}
