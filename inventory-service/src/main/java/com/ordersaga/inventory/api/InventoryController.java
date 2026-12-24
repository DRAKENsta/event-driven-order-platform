package com.ordersaga.inventory.api;

import com.ordersaga.inventory.domain.InventoryItem;
import com.ordersaga.inventory.domain.InventoryItemRepository;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/inventory")
@Tag(name = "Inventory")
public class InventoryController {

  private final InventoryItemRepository itemRepository;

  public InventoryController(InventoryItemRepository itemRepository) {
    this.itemRepository = itemRepository;
  }

  @GetMapping
  @PreAuthorize("hasAnyRole('customer','admin')")
  @Operation(summary = "List stock levels")
  public List<StockView> list() {
    return itemRepository.findAll().stream().map(StockView::from).toList();
  }

  @GetMapping("/{sku}")
  @PreAuthorize("hasAnyRole('customer','admin')")
  @Operation(summary = "Get stock for a SKU")
  public StockView get(@PathVariable String sku) {
    InventoryItem item =
        itemRepository
            .findById(sku)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "SKU not found"));
    return StockView.from(item);
  }

  public record StockView(String sku, int available, int reserved) {
    static StockView from(InventoryItem item) {
      return new StockView(item.getSku(), item.getAvailable(), item.getReserved());
    }
  }
}
