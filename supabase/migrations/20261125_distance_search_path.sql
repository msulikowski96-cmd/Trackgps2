-- Ostrzeżenie Supabase "Function Search Path Mutable": stała ścieżka wyszukiwania dla funkcji odległości.
alter function private.distance_m(double precision, double precision, double precision, double precision) set search_path = '';
