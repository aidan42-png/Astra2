// Same entry-point pattern used by Morrow's libmorrow-qwen.so.
// The Android app launches this packaged PIE binary as a child process.
int llama_server(int argc, char ** argv);

int main(int argc, char ** argv) {
    return llama_server(argc, argv);
}
