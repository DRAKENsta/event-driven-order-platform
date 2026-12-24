import { HttpClient, HttpHeaders } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, forkJoin, map } from 'rxjs';
import { DltMessage, DltRow, Order, PageResponse, Saga, Stock } from './models';

const ORDERS = 'http://localhost:8081';
const PAYMENTS = 'http://localhost:8082';
const INVENTORY = 'http://localhost:8083';
const NOTIFICATIONS = 'http://localhost:8084';

@Injectable({ providedIn: 'root' })
export class ApiService {
  private readonly http = inject(HttpClient);

  listOrders(status?: string): Observable<PageResponse<Order>> {
    const query = status ? `?status=${encodeURIComponent(status)}&size=50` : '?size=50';
    return this.http.get<PageResponse<Order>>(`${ORDERS}/api/v1/orders${query}`);
  }

  getOrder(id: string): Observable<Order> {
    return this.http.get<Order>(`${ORDERS}/api/v1/orders/${id}`);
  }

  getSaga(id: string): Observable<Saga> {
    return this.http.get<Saga>(`${ORDERS}/api/v1/orders/${id}/saga`);
  }

  placeOrder(sku: string, quantity: number, unitPrice: number): Observable<Order> {
    const headers = new HttpHeaders({
      'Idempotency-Key': crypto.randomUUID(),
    });
    return this.http.post<Order>(
      `${ORDERS}/api/v1/orders`,
      {
        currency: 'USD',
        items: [{ sku, quantity, unitPrice }],
      },
      { headers },
    );
  }

  listStock(): Observable<Stock[]> {
    return this.http.get<Stock[]>(`${INVENTORY}/api/v1/inventory`);
  }

  listAllDlt(): Observable<DltRow[]> {
    const sources = [
      { service: 'order-service', baseUrl: ORDERS },
      { service: 'payment-service', baseUrl: PAYMENTS },
      { service: 'inventory-service', baseUrl: INVENTORY },
      { service: 'notification-service', baseUrl: NOTIFICATIONS },
    ];
    return forkJoin(
      sources.map((source) =>
        this.http.get<DltMessage[]>(`${source.baseUrl}/api/v1/admin/dlt`).pipe(
          map((messages) =>
            messages.map((message) => ({
              ...message,
              service: source.service,
              baseUrl: source.baseUrl,
            })),
          ),
        ),
      ),
    ).pipe(map((groups) => groups.flat()));
  }

  replayDlt(baseUrl: string, id: string): Observable<DltMessage> {
    return this.http.post<DltMessage>(`${baseUrl}/api/v1/admin/dlt/${id}/replay`, {});
  }
}
